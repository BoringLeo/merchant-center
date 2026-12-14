package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Passwords {
    private Passwords() {}

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    private static final int MIN_LENGTH = 8;
    private static final int MAX_LENGTH = 30;
    private static final String SYMBOLS = "!@#$%^&*()_+-=.?";

    public static boolean allowed(String password) {
        if (password == null || password.length() < MIN_LENGTH || password.length() > MAX_LENGTH) return false;
        int classes = 0;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c >= 'A' && c <= 'Z') classes |= 1;
            else if (c >= 'a' && c <= 'z') classes |= 2;
            else if (c >= '0' && c <= '9') classes |= 4;
            else if (SYMBOLS.indexOf(c) >= 0) classes |= 8;
            else return false;
        }
        return Integer.bitCount(classes) >= 3;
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
                    "密码须为 " + MIN_LENGTH + " 至 " + MAX_LENGTH
                            + " 位，大写字母、小写字母、数字、特殊字符中至少包含三类。特殊字符仅限 " + SYMBOLS);
        }
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var enc = Base64.getEncoder();
        return "pbkdf2-sha256$" + ITERATIONS + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(derive(password, salt));
    }

    public static boolean verify(String password, String hash) {
        // 保留旧密码的验证上限，用户登录后可以按新规则修改密码。
        if (password == null || password.isEmpty() || password.length() > 128) return false;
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
