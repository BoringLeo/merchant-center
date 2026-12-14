package cn.merchant.callback.domain.gateway;

import cn.merchant.callback.domain.InboxEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InboxGateway {
    boolean enqueue(String key, String kind, String cipher, String signature, String timestamp, String nonce,
                    Instant now, String trace);
    boolean enqueueSnapshot(String key, String groupId, Instant now);
    void recover(Instant now);
    List<String> due(Instant now, List<String> kinds, int limit);
    Optional<InboxEvent> claim(String key, Instant now, Instant leaseUntil);
    void complete(String key, int attempt, String outcome);
    void retry(String key, int attempt, Instant next);
    void fail(String key, int attempt);

    boolean reserveWelcome(String key, String event, Instant now);
    void recordWelcome(String key, String outcome);
    void expirePendingWelcomes(Instant before);
}
