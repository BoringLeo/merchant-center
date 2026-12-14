package cn.merchant.callback.infrastructure.wecom;

import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Enterprise self-built application callback envelope. Configured keys never leave this process. */
public final class WecomCrypto {
    private static final int MAX_BYTES = 256 * 1024;
    private static final int PAYLOAD_OFFSET = 20;
    private static final int PADDING_BLOCK = 32;

    private WecomCrypto() {}

    public static String decrypt(String token, String aesKey, String corpId, String signature,
                                 String timestamp, String nonce, String ciphertext) {
        if (token == null || token.isBlank() || aesKey == null || aesKey.length() != 43
                || corpId == null || corpId.isBlank() || signature == null || signature.length() != 40
                || timestamp == null || timestamp.isEmpty() || timestamp.length() > 20
                || nonce == null || nonce.isEmpty() || nonce.length() > 256
                || ciphertext == null || ciphertext.isEmpty() || ciphertext.length() > MAX_BYTES) {
            throw invalid();
        }
        try {
            String[] components = {token, timestamp, nonce, ciphertext};
            Arrays.sort(components);
            byte[] expected = MessageDigest.getInstance("SHA-1")
                    .digest(String.join("", components).getBytes(StandardCharsets.UTF_8));
            if (!MessageDigest.isEqual(expected, HexFormat.of().parseHex(signature))) {
                throw invalid();
            }
            byte[] key = Base64.getDecoder().decode(aesKey + "=");
            byte[] encrypted = Base64.getDecoder().decode(ciphertext);
            if (key.length != 32 || encrypted.length == 0 || encrypted.length % PADDING_BLOCK != 0) {
                throw invalid();
            }
            Cipher aes = Cipher.getInstance("AES/CBC/NoPadding");
            aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(key, 0, 16));
            byte[] data = aes.doFinal(encrypted);
            int end = unpaddedLength(data);
            if (end < PAYLOAD_OFFSET) {
                throw invalid();
            }
            int messageLength = ByteBuffer.wrap(data, 16, 4).getInt();
            if (messageLength < 0 || messageLength > end - PAYLOAD_OFFSET) {
                throw invalid();
            }
            int receiverOffset = PAYLOAD_OFFSET + messageLength;
            byte[] receiver = Arrays.copyOfRange(data, receiverOffset, end);
            if (!MessageDigest.isEqual(receiver, corpId.getBytes(StandardCharsets.UTF_8))) {
                throw invalid();
            }
            return StandardCharsets.UTF_8.newDecoder()
                    .decode(ByteBuffer.wrap(data, PAYLOAD_OFFSET, messageLength)).toString();
        } catch (GeneralSecurityException | CharacterCodingException | IllegalArgumentException ignored) {
            throw invalid();
        }
    }

    private static int unpaddedLength(byte[] data) {
        int pad = Byte.toUnsignedInt(data[data.length - 1]);
        if (pad < 1 || pad > PADDING_BLOCK || pad > data.length) {
            throw invalid();
        }
        for (int i = data.length - pad; i < data.length; i++) {
            if (Byte.toUnsignedInt(data[i]) != pad) {
                throw invalid();
            }
        }
        return data.length - pad;
    }

    /** Returns only scalar children of the root. Nested vendor extensions cannot shadow a field. */
    public static Map<String, String> fields(String xml) {
        if (xml == null || xml.isEmpty() || xml.length() > MAX_BYTES
                || xml.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw invalid();
        }
        XMLInputFactory factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((publicId, systemId, baseUri, namespace) -> {
            throw new XMLStreamException("Unsupported XML reference");
        });

        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(xml));
            try {
                return scalarChildren(reader);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException ignored) {
            throw invalid();
        }
    }

    private static Map<String, String> scalarChildren(XMLStreamReader reader) throws XMLStreamException {
        Map<String, String> values = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        int depth = 0;
        String name = null;
        StringBuilder value = null;
        while (reader.hasNext()) {
            switch (reader.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    depth++;
                    String local = reader.getLocalName();
                    if (depth <= 2 && reader.getNamespaceURI() != null && !reader.getNamespaceURI().isEmpty()) {
                        throw invalid();
                    }
                    if (depth == 1 && !"xml".equals(local)) {
                        throw invalid();
                    }
                    if (depth == 2) {
                        if (!seen.add(local)) {
                            throw invalid();
                        }
                        name = local;
                        value = new StringBuilder();
                    } else if (depth > 2) {
                        value = null;
                    }
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> {
                    if (depth == 2 && value != null) {
                        value.append(reader.getText());
                    }
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    if (depth == 2 && value != null) {
                        values.put(name, value.toString());
                    }
                    if (depth == 2) {
                        value = null;
                    }
                    depth--;
                }
                case XMLStreamConstants.DTD, XMLStreamConstants.ENTITY_REFERENCE -> throw invalid();
                default -> { }
            }
        }
        return Map.copyOf(values);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid WeCom callback");
    }
}
