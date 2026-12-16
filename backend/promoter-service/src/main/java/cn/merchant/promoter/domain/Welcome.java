package cn.merchant.promoter.domain;

import java.util.Arrays;

public record Welcome(String text, String image) {
    public record Staff(String id, Welcome welcome) {}

    public record Rule(boolean enabled, String[] parts) {
        public Welcome apply(Welcome fallback) {
            if (!enabled) return new Welcome("", "");
            if (parts == null || parts.length > 10 || Arrays.stream(parts).anyMatch(t -> t == null || t.isBlank()))
                throw invalid();
            String message = String.join("\n", parts);
            if (message.length() > 1000 || message.isBlank()) throw invalid();
            return new Welcome(message, fallback.image());
        }
    }

    public static Problem invalid() {
        return new Problem(409, "客服欢迎语配置有误，请联系运营。");
    }
}
