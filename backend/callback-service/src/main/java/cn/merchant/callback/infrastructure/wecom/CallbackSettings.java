package cn.merchant.callback.infrastructure.wecom;

import cn.merchant.callback.domain.gateway.CallbackCodec;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Base64;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class CallbackSettings implements CallbackCodec {
    private final String corp;
    private final String token;
    private final String aesKey;
    private final Map<String,String> groupImages;

    public CallbackSettings(Environment env, ObjectMapper mapper) {
        corp = required(env, "WECOM_CORP_ID");
        // The URL challenge needs only callback keys. Outbound welcome and group reads also need the app secret.
        String secret = env.getProperty("WECOM_APP_SECRET");
        if (secret == null || secret.isBlank()) secret = env.getProperty("WECOM_SECRET");
        if (secret == null || secret.isBlank() || !secret.equals(secret.strip())) {
            throw new IllegalStateException("Missing or invalid WECOM_APP_SECRET");
        }
        token = required(env, "WECOM_CALLBACK_TOKEN");
        aesKey = required(env, "WECOM_CALLBACK_AES_KEY");
        if (!aesKey.matches("[A-Za-z0-9+/]{43}") || Base64.getDecoder().decode(aesKey + "=").length != 32) {
            throw new IllegalStateException("Invalid WECOM_CALLBACK_AES_KEY");
        }
        try {
            groupImages = Map.copyOf(mapper.readValue(env.getProperty("WECOM_GROUP_QR_JSON", "{}"),
                    new TypeReference<Map<String,String>>() {}));
        } catch (Exception invalid) {
            throw new IllegalStateException("Invalid WECOM_GROUP_QR_JSON configuration");
        }
    }

    @Override public String corp() { return corp; }
    @Override public String groupImage(String groupId) { return groupImages.get(groupId); }
    @Override public Map<String,String> fields(String xml) { return WecomCrypto.fields(xml); }

    @Override public String decrypt(String signature, String timestamp, String nonce, String cipher) {
        return WecomCrypto.decrypt(token, aesKey, corp, signature, timestamp, nonce, cipher);
    }

    private static String required(Environment env, String name) {
        String value = env.getProperty(name);
        if (value == null || value.isBlank() || !value.equals(value.strip()))
            throw new IllegalStateException("Missing or invalid " + name);
        return value;
    }
}
