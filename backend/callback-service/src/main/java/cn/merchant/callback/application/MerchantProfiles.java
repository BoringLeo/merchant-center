package cn.merchant.callback.application;

import cn.merchant.callback.domain.gateway.AttributionGateway;
import cn.merchant.callback.domain.gateway.WecomGateway;
import cn.merchant.common.Telemetry;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/** Best-effort enrichment. Raw contact IDs stay in memory and are never queued for durable retry. */
@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class MerchantProfiles {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().name("wecom-profile").daemon().factory(),
            new ThreadPoolExecutor.AbortPolicy());
    private final AttributionGateway records;
    private final WecomGateway client;
    private final Telemetry log;

    public MerchantProfiles(AttributionGateway records, WecomGateway client, Telemetry log) {
        this.records = records;
        this.client = client;
        this.log = log;
    }

    public void enqueue(String merchant, String external) {
        String trace = Telemetry.traceId();
        try {
            worker.execute(() -> Telemetry.withTrace(trace, () -> fill(merchant, external)));
        } catch (RejectedExecutionException full) {
            // Do not fall back to blocking network or database work on the callback thread.
            LoggerFactory.getLogger(MerchantProfiles.class).warn("event=merchant.profile.skipped trace={}", trace);
        }
    }

    private void fill(String merchant, String external) {
        try {
            if (records.hasProfile(merchant)) return;
            records.addProfileIfAbsent(merchant, client.customerName(external));
        } catch (RuntimeException failure) {
            log.log("merchant.profile.unavailable", "WARN", "", "客户昵称未同步，保留原有业绩归属");
        }
    }

    @PreDestroy
    public void shutdown() {
        worker.shutdownNow();
    }
}
