package cn.merchant.callback;

import cn.merchant.common.Telemetry;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Best-effort enrichment. Raw contact IDs stay in memory and are never queued for durable retry. */
@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
class MerchantProfiles {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(16), Thread.ofPlatform().name("wecom-profile").daemon().factory(),
            new ThreadPoolExecutor.AbortPolicy());
    private final JdbcTemplate db;
    private final WecomClient client;
    private final Telemetry log;

    MerchantProfiles(JdbcTemplate db, WecomClient client, Telemetry log) {
        this.db = db;
        this.client = client;
        this.log = log;
    }

    void enqueue(String merchant, String external) {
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
            if (db.queryForObject("SELECT COUNT(*) FROM mc_merchant_profile WHERE merchant_key=?",
                    Integer.class, merchant) != 0) return;
            String name = client.customerName(external);
            db.update("INSERT INTO mc_merchant_profile(merchant_key,display_name) VALUES(?,?)", merchant, name);
        } catch (DuplicateKeyException existing) {
            // A manually supplied name inserted during the network call wins.
        } catch (RuntimeException failure) {
            log.log("merchant.profile.unavailable", "WARN", "", "客户昵称未同步，保留原有业绩归属");
        }
    }

    @PreDestroy
    void shutdown() {
        worker.shutdownNow();
    }
}
