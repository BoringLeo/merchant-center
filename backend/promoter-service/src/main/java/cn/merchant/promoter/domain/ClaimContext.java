package cn.merchant.promoter.domain;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

public record ClaimContext(long promoterNo, String previousKey, Configuration configuration) {
    public record Configuration(String code, long industryNo, int version, List<String> staff) {
        public Configuration {
            staff = List.copyOf(staff);
            Channel.requireStaffLimit(staff.size());
        }

        // WeCom permits 30 bytes. The revision separates old QR codes even when
        // a directory sync changes available staff without editing the industry.
        String revision() {
            try {
                var digest = MessageDigest.getInstance("SHA-256");
                byte[] hash = digest.digest((version + ":" + String.join(",", staff)).getBytes(StandardCharsets.UTF_8));
                String result = new BigInteger(1, hash).mod(BigInteger.valueOf(36).pow(8)).toString(36);
                return "0".repeat(8 - result.length()) + result;
            } catch (NoSuchAlgorithmException unavailable) {
                throw new IllegalStateException(unavailable);
            }
        }
    }

    public String state() {
        return promoterNo + "-" + configuration.industryNo() + "-" + configuration.revision();
    }
}
