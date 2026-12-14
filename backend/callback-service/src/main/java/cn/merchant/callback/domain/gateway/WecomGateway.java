package cn.merchant.callback.domain.gateway;

import java.util.List;

public interface WecomGateway {
    List<Member> members(String groupId);
    List<String> customers(String staffId);
    String customerName(String externalId);
    void sendTextWelcome(String welcomeCode, String text);
    void sendWelcome(String welcomeCode, String text, String groupQrUrl);
    String createGroupWay(String group, String state);
    String groupQr(String group, String state, String configId);
    String transferGroupImage(String url);

    record Member(String userId, long joinedEpoch) { }

    /** No raw upstream message, URI, credentials or customer identifier crosses this boundary. */
    final class ApiFailure extends RuntimeException {
        private final Integer errorCode;
        private final boolean uncertain;

        public ApiFailure(String reason, Integer errorCode, boolean uncertain) {
            super(reason);
            this.errorCode = errorCode;
            this.uncertain = uncertain;
        }

        public Integer errorCode() { return errorCode; }
        public boolean uncertain() { return uncertain; }
        public boolean configurationError() {
            if (errorCode == null) return "WECOM_CREDENTIALS_MISSING".equals(getMessage());
            return switch (errorCode) {
                case 48002, 60011, 60020 -> true;
                default -> false;
            };
        }
    }
}
