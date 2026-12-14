package cn.merchant.callback.domain;

import java.time.Instant;

public record InboxEvent(String kind, String cipher, String signature, String timestamp, String nonce,
                         String groupId, int attempt, Instant received, String traceId) {
    public boolean allowRetry() { return attempt < 6; }
    public long retryDelay() { return Math.min(300, 1L << attempt); }

    /** 企微成员列表可能晚于变更回调更新。仅对有效的群变更再核实两次。 */
    public long groupCheckDelay(String outcome) {
        if (!"DONE".equals(outcome)) return 0;
        return switch (attempt) {
            case 1 -> 3;
            case 2 -> 15;
            default -> 0;
        };
    }

    @Override public String toString() { return "InboxEvent[kind=" + kind + ", attempt=" + attempt + "]"; }
}
