package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.common.application.OperationalLog;
import cn.merchant.common.infrastructure.persistence.mapper.RuntimeMapper;
import cn.merchant.promoter.infrastructure.persistence.mapper.ClaimLogMapper;
import cn.merchant.promoter.infrastructure.persistence.mapper.ClaimLogMapper.Entry;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Primary
public class ClaimLog implements OperationalLog {
    private final RuntimeMapper direct;
    private final ClaimLogMapper batches;
    private final ArrayBlockingQueue<Entry> queue = new ArrayBlockingQueue<>(8192);

    public ClaimLog(RuntimeMapper direct, ClaimLogMapper batches) {
        this.direct = direct;
        this.batches = batches;
    }

    // Only successful claim telemetry can be deferred. Receipts, errors and
    // all other events keep their existing synchronous persistence.
    @Override public void append(String service, String event, String level, String trace, String entity, String detail) {
        boolean claim = "claim".equals(event) ||
                ("http.request".equals(event) && detail.startsWith("POST /api/claims status=200 "));
        if (claim && "INFO".equals(level) &&
                queue.offer(new Entry(service, event, level, trace, entity, detail, Instant.now()))) return;
        direct.append(service, event, level, trace, entity, detail);
    }

    @Scheduled(fixedDelay = 50)
    public synchronized void flush() {
        if (queue.isEmpty()) return;
        var batch = new ArrayList<Entry>(256);
        if (queue.drainTo(batch, 256) == 0) return;
        try {
            batches.appendAll(batch);
        } catch (RuntimeException failure) {
            // Telemetry already emitted each entry to the application log.
            LoggerFactory.getLogger(ClaimLog.class).warn("claim log batch failed size={} cause={}",
                    batch.size(), failure.getClass().getSimpleName());
        }
    }

    @PreDestroy
    public void close() {
        while (!queue.isEmpty()) flush();
    }
}
