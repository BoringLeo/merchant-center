package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Passwords {
    private Passwords() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    // SHA-256 fingerprint for the weak-password denylist only. Credentials use salted PBKDF2.
    private static final byte[] BLOCKED_SHA256 = HexFormat.of().parseHex(
            "18bd4ebd1a9436142d16224c33327a9b8323ac8949af256d1c37930c6308b2db");

    private static boolean blocked(String password) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(BLOCKED_SHA256, digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("密码校验算法不可用", e);
        }
    }

    public static boolean allowed(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) return false;
        int classes = 0;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c >= 'A' && c <= 'Z') classes |= 1;
            else if (c >= 'a' && c <= 'z') classes |= 2;
            else if (c >= '0' && c <= '9') classes |= 4;
            else if ("!@#$%^&*()_+-=.?".indexOf(c) >= 0) classes |= 8;
            else return false;
        }
        return Integer.bitCount(classes) >= 3 && !blocked(password);
    }

    private static byte[] derive(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("密码摘要算法不可用", ex);
        } finally {
            spec.clearPassword();
        }
    }

    public static String hash(String password) {
        if (!allowed(password)) {
            throw new BusinessException(400,
                    "请设置 8 到 128 位密码，仅限大小写字母、数字及 !@#$%^&*()_+-=.?，至少包含三类并避开常见弱密码");
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var enc = Base64.getEncoder();
        return "pbkdf2-sha256$" + ITERATIONS + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(derive(password, salt));
    }

    public static boolean verify(String password, String hash) {
        if (password == null || password.isEmpty() || password.length() > 128 || blocked(password)) return false;
        if (hash == null || !hash.startsWith("pbkdf2-sha256$" + ITERATIONS + "$")) return false;
        String[] parts = hash.split("\\$");
        if (parts.length != 4) return false;
        try {
            var dec = Base64.getDecoder();
            return MessageDigest.isEqual(derive(password, dec.decode(parts[2])), dec.decode(parts[3]));
        } catch (IllegalArgumentException badHash) {
            return false;
        }
    }
}
