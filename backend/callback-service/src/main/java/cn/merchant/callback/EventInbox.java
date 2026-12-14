package cn.merchant.callback;

import cn.merchant.common.Telemetry;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.*;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
@DependsOn("callbackSchema")
class EventInbox {
    private static final int MAX_ATTEMPTS = 6;
    private final ThreadPoolExecutor contactWorkers = pool(4);
    private final ThreadPoolExecutor groupWorkers = pool(2);

    private static ThreadPoolExecutor pool(int size) {
        return new ThreadPoolExecutor(size, size, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(12), new ThreadPoolExecutor.AbortPolicy());
    }
    private final JdbcTemplate db;
    private final Attribution stats;
    private final CallbackSettings config;
    private final WecomEvents events;
    private final Telemetry log;

    EventInbox(JdbcTemplate db, Attribution stats, CallbackSettings config, WecomEvents events, Telemetry log) {
        this.db = db;
        this.stats = stats;
        this.config = config;
        this.events = events;
        this.log = log;
    }

    void accept(String key, String kind, String cipher, String signature, String timestamp, String nonce) {
        Timestamp now = Timestamp.from(Instant.now());
        try {
            db.update("""
                INSERT INTO mc_cb_event(event_key, kind, payload, msg_sig, sent_at, nonce, status,
                  next_at, created_at, trace_key) VALUES(?,?,?,?,?,?,'READY',?,?,?)
                """, key, kind, cipher, signature, timestamp, nonce, now, now, Telemetry.traceId());
        } catch (DuplicateKeyException repeated) {
            log.log("callback.duplicate", "INFO", key.substring(0, 12), "相同回调已可靠接收");
            return;
        }
        log.log("callback.received", "INFO", key.substring(0, 12), "回调已验签、解密并入队");
        submit(key, "contact".equals(kind));
    }

    @Scheduled(fixedDelay = 1500, initialDelay = 1500)
    void recover() {
        Timestamp now = Timestamp.from(Instant.now());
        db.update("UPDATE mc_cb_event SET status='READY',lease_until=NULL WHERE status='WORKING' AND lease_until<?", now);
        // Separate work queues prevent slow group reads from consuming the welcome delivery window.
        for (boolean contact : new boolean[]{true, false}) {
            String types = contact ? "('contact')" : "('group','snapshot')";
            var due = db.queryForList("SELECT event_key FROM mc_cb_event WHERE status='READY' AND next_at<=? AND kind IN "
                    + types + " ORDER BY next_at LIMIT 6", String.class, now);
            due.forEach(key -> submit(key, contact));
        }
    }

    @Scheduled(fixedDelayString = "${merchant.callback.reconcile-ms:300000}", initialDelay = 60000)
    void reconcile() {
        Instant time = Instant.now();
        Timestamp now = Timestamp.from(time);
        for (String group : stats.activeGroups()) {
            if (group.isBlank()) continue;
            String key = Keys.hash("snapshot", config.corp, group, String.valueOf(time.getEpochSecond() / 60));
            try {
                db.update("""
                    INSERT INTO mc_cb_event(event_key,kind,group_key,status,next_at,created_at)
                    VALUES(?,'snapshot',?,'READY',?,?)
                    """, key, group, now, now);
            } catch (DuplicateKeyException alreadyQueued) { continue; }
            submit(key, false);
        }
        // A process may have died after calling the remote API. This is evidence for manual follow-up.
        db.update("UPDATE mc_cb_welcome SET status='UNCERTAIN' WHERE status='SENDING' AND recorded_at<?",
                Timestamp.from(time.minusSeconds(90)));
    }

    private void submit(String key, boolean contact) {
        try {
            (contact ? contactWorkers : groupWorkers).execute(() -> process(key));
        } catch (RejectedExecutionException busy) {
            // The durable row is still READY. A later scheduler tick picks it up.
        }
    }

    private record Row(String kind, String cipher, String signature, String timestamp, String nonce,
                       String groupId, int attempt, Instant received, String traceId) {}

    private void process(String key) {
        Instant now = Instant.now();
        if (db.update("""
            UPDATE mc_cb_event SET status='WORKING',attempts=attempts+1,lease_until=?
            WHERE event_key=? AND status='READY' AND next_at<=?
            """, Timestamp.from(now.plusSeconds(90)), key, Timestamp.from(now)) == 0) return;
        Row row = db.queryForObject("""
            SELECT kind,payload,msg_sig,sent_at,nonce,group_key,attempts,created_at,trace_key FROM mc_cb_event
            WHERE event_key=?
            """, (r, i) -> new Row(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                r.getString(5), r.getString(6), r.getInt(7), r.getTimestamp(8).toInstant(), r.getString(9)), key);
        Telemetry.withTrace(row.traceId() == null ? key.substring(0, 24) : row.traceId(), () -> handle(key, row));
    }

    private void handle(String key, Row row) {
        try {
            String outcome = "DONE";
            if ("snapshot".equals(row.kind())) {
                outcome = events.group(key, row.groupId());
            } else {
                var fields = WecomCrypto.fields(config.decrypt(row.signature(), row.timestamp(), row.nonce(), row.cipher()));
                if ("change_external_chat".equals(fields.get("Event"))) {
                    String groupId = fields.get("ChatId");
                    outcome = "dismiss".equals(fields.get("ChangeType")) ? "IGNORED" : events.group(key, groupId);
                    // Vendor membership can lag the notification. Re-read only groups inside the pilot.
                    if ("DONE".equals(outcome) && row.attempt() < 3) {
                        reschedule(key, row.attempt(), row.attempt() == 1 ? 3 : 15);
                        return;
                    }
                } else {
                    outcome = events.contact(key, row.received(), fields);
                }
            }
            db.update("""
                UPDATE mc_cb_event SET status=?,payload=NULL,msg_sig=NULL,nonce=NULL,lease_until=NULL
                WHERE event_key=? AND status='WORKING' AND attempts=?
                """, outcome, key, row.attempt());
        } catch (RuntimeException ex) {
            boolean canRetry = !(ex instanceof IllegalArgumentException);
            if (ex instanceof WecomClient.ApiFailure failure) {
                canRetry = !failure.configurationError();
                log.log("group.api_error", "WARN", key.substring(0, 12), failure.getMessage());
            }
            if (canRetry && row.attempt() < MAX_ATTEMPTS) {
                reschedule(key, row.attempt(), Math.min(300, 1L << row.attempt()));
                return;
            }
            db.update("""
                UPDATE mc_cb_event SET status='FAILED',lease_until=NULL
                WHERE event_key=? AND status='WORKING' AND attempts=?
                """, key, row.attempt());
            log.log("callback.failed", "ERROR", key.substring(0, 12), "处理失败，检查配置后由运维重排");
        }
    }

    private void reschedule(String key, int attempt, long delay) {
        db.update("""
            UPDATE mc_cb_event SET status='READY',next_at=?,lease_until=NULL
            WHERE event_key=? AND status='WORKING' AND attempts=?
            """, Timestamp.from(Instant.now().plusSeconds(delay)), key, attempt);
    }

    @PreDestroy
    void shutdown() {
        contactWorkers.shutdown();
        groupWorkers.shutdown();
    }
}
