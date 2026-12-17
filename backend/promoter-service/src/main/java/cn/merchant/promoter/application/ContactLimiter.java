package cn.merchant.promoter.application;

import cn.merchant.promoter.domain.gateway.WechatGateway;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Per-instance limits. Size these against the tenant's quota across all replicas.
@Component
public final class ContactLimiter {
    private final Semaphore slots;
    private final long interval;
    private long next = System.nanoTime();

    public ContactLimiter(@Value("${PROMOTER_WECOM_QPS:100}") int qps,
                          @Value("${PROMOTER_WECOM_CONCURRENCY:8}") int concurrency) {
        if (qps < 1 || concurrency < 1) throw new IllegalArgumentException("WeCom limits must be positive");
        slots = new Semaphore(concurrency, true);
        interval = TimeUnit.SECONDS.toNanos(1) / qps;
    }

    private synchronized long delay() {
        long now = System.nanoTime();
        long wait = Math.max(next - now, 0);
        if (wait > TimeUnit.SECONDS.toNanos(5)) throw busy();
        next = now + wait + interval;
        return wait;
    }

    private static WechatGateway.SafeRetry busy() {
        return new WechatGateway.SafeRetry(503, "当前领码人数较多，请稍后重试。");
    }

    <T> T call(Supplier<T> action) {
        try {
            if (!slots.tryAcquire(5, TimeUnit.SECONDS)) throw busy();
            try {
                TimeUnit.NANOSECONDS.sleep(delay());
                return action.get();
            } finally {
                slots.release();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw busy();
        }
    }
}
