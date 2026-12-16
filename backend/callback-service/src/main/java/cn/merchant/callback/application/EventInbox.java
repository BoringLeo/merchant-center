package cn.merchant.callback.application;

import cn.merchant.callback.domain.InboxEvent;
import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.gateway.CallbackCodec;
import cn.merchant.callback.domain.gateway.InboxGateway;
import cn.merchant.callback.domain.gateway.WecomGateway;
import cn.merchant.common.Telemetry;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
@DependsOn("callbackSchema")
public class EventInbox {
    private final ThreadPoolExecutor contactWorkers = pool(4);
    private final ThreadPoolExecutor groupWorkers = pool(2);
    private final InboxGateway inbox;
    private final Attribution stats;
    private final CallbackCodec config;
    private final WecomEvents events;
    private final Telemetry log;

    public EventInbox(InboxGateway inbox, Attribution stats, CallbackCodec config, WecomEvents events, Telemetry log) {
        this.inbox = inbox;
        this.stats = stats;
        this.config = config;
        this.events = events;
        this.log = log;
    }

    private static ThreadPoolExecutor pool(int size) {
        return new ThreadPoolExecutor(size, size, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(12), new ThreadPoolExecutor.AbortPolicy());
    }

    public void accept(String key, String kind, String cipher, String signature, String timestamp, String nonce) {
        if (!inbox.enqueue(key, kind, cipher, signature, timestamp, nonce, Instant.now(), Telemetry.traceId())) {
            log.log("callback.duplicate", "INFO", key.substring(0, 12), "相同回调已可靠接收");
            return;
        }
        log.log("callback.received", "INFO", key.substring(0, 12), "回调已验签、解密并入队");
        submit(key, "contact".equals(kind));
    }

    public void recover() {
        Instant now = Instant.now();
        inbox.recover(now);
        // 群成员拉取慢时也要保留加友欢迎消息的处理能力。
        inbox.due(now, List.of("contact"), 6).forEach(key -> submit(key, true));
        inbox.due(now, List.of("group", "snapshot"), 6).forEach(key -> submit(key, false));
    }

    public void reconcile() {
        Instant time = Instant.now();
        for (String group : stats.activeGroups()) {
            String key = Keys.hash("snapshot", config.corp(), group, String.valueOf(time.getEpochSecond() / 60));
            if (inbox.enqueueSnapshot(key, group, time)) submit(key, false);
        }
        // 发送后进程异常退出时保留未确认状态，避免再次发送。
        inbox.expirePendingWelcomes(time.minusSeconds(90));
    }

    private void submit(String key, boolean contact) {
        try {
            (contact ? contactWorkers : groupWorkers).execute(() -> process(key));
        } catch (RejectedExecutionException busy) {
            // The durable row is still READY. A later scheduler tick picks it up.
        }
    }

    private void process(String key) {
        Instant now = Instant.now();
        inbox.claim(key, now, now.plusSeconds(90)).ifPresent(row -> {
            String trace = row.traceId() == null ? key.substring(0, 24) : row.traceId();
            Telemetry.withTrace(trace, () -> handle(key, row));
        });
    }

    private void handle(String key, InboxEvent row) {
        try {
            String outcome;
            if ("snapshot".equals(row.kind())) {
                outcome = events.group(key, row.groupId());
            } else {
                var fields = config.fields(config.decrypt(row.signature(), row.timestamp(), row.nonce(), row.cipher()));
                if ("change_external_chat".equals(fields.get("Event"))) {
                    String groupId = fields.get("ChatId");
                    boolean dismiss = "dismiss".equals(fields.get("ChangeType"));
                    outcome = dismiss ? events.dismiss(key, groupId, fields.get("CreateTime")) : events.group(key, groupId);
                    // Vendor membership can lag the notification. Re-read only groups inside the pilot.
                    long delay = dismiss ? 0 : row.groupCheckDelay(outcome);
                    if (delay > 0) {
                        reschedule(key, row.attempt(), delay);
                        return;
                    }
                } else {
                    outcome = events.contact(key, row.received(), fields);
                }
            }
            inbox.complete(key, row.attempt(), outcome);
        } catch (RuntimeException ex) {
            boolean canRetry = !(ex instanceof IllegalArgumentException);
            if (ex instanceof WecomGateway.ApiFailure failure) {
                canRetry = !failure.configurationError();
                log.log("group.api_error", "WARN", key.substring(0, 12), failure.getMessage());
            }
            if (canRetry && row.allowRetry()) {
                reschedule(key, row.attempt(), row.retryDelay());
                return;
            }
            inbox.fail(key, row.attempt());
            log.log("callback.failed", "ERROR", key.substring(0, 12), "处理失败，检查配置后由运维重排");
        }
    }

    private void reschedule(String key, int attempt, long delay) {
        inbox.retry(key, attempt, Instant.now().plusSeconds(delay));
    }

    @PreDestroy
    public void shutdown() {
        contactWorkers.shutdown();
        groupWorkers.shutdown();
    }
}
