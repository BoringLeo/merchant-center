package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.InboxEvent;
import cn.merchant.callback.domain.gateway.InboxGateway;
import cn.merchant.callback.infrastructure.persistence.mapper.InboxMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MyBatisInboxGateway implements InboxGateway {
    private final InboxMapper mapper;

    public MyBatisInboxGateway(InboxMapper mapper) { this.mapper = mapper; }

    @Override public boolean enqueue(String key, String kind, String cipher, String signature, String timestamp,
                                     String nonce, Instant now, String trace) {
        return Inserts.once(() -> mapper.enqueue(key, kind, cipher, signature, timestamp, nonce, now, trace));
    }

    @Override public boolean enqueueSnapshot(String key, String groupId, Instant now) {
        return Inserts.once(() -> mapper.enqueueSnapshot(key, groupId, now));
    }

    @Override public void recover(Instant now) { mapper.recover(now); }
    @Override public List<String> due(Instant now, List<String> kinds, int limit) {
        return mapper.due(now, kinds, limit);
    }

    /** 先认领再读取当前尝试次数。返回前提交，远程调用不占用行锁。 */
    @Override @Transactional
    public Optional<InboxEvent> claim(String key, Instant now, Instant leaseUntil) {
        if (mapper.claim(key, now, leaseUntil) == 0) return Optional.empty();
        var row = mapper.read(key);
        return Optional.of(new InboxEvent(row.kind(), row.cipher(), row.signature(), row.timestamp(), row.nonce(),
                row.groupId(), row.attempt(), row.received(), row.traceId()));
    }

    @Override public void complete(String key, int attempt, String outcome) { mapper.complete(key, attempt, outcome); }
    @Override public void retry(String key, int attempt, Instant next) { mapper.retry(key, attempt, next); }
    @Override public void fail(String key, int attempt) { mapper.fail(key, attempt); }
    @Override public boolean reserveWelcome(String key, String event, Instant now) {
        return Inserts.once(() -> mapper.reserveWelcome(key, event, now));
    }

    @Override public void recordWelcome(String key, String outcome) { mapper.recordWelcome(key, outcome); }
    @Override public void expirePendingWelcomes(Instant before) { mapper.expirePendingWelcomes(before); }
}
