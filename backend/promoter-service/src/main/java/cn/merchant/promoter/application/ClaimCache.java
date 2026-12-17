package cn.merchant.promoter.application;

import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

// Bounded local cache. Waiters share the result (including failures) but never
// hold a JDBC connection or a cache monitor while the supplier runs.
final class ClaimCache<K, V> {
    private record Entry<V>(V value, long expires) {}
    private final LinkedHashMap<K, Entry<V>> values = new LinkedHashMap<>(16, 0.75f, true);
    private final HashMap<K, CompletableFuture<V>> pending = new HashMap<>();
    private final long lifetime;
    private final int capacity;

    ClaimCache(int capacity, Duration ttl) {
        this.capacity = capacity;
        lifetime = ttl.toNanos();
    }

    V get(K key, Supplier<V> load) {
        var created = new CompletableFuture<V>();
        CompletableFuture<V> existing;
        synchronized (this) {
            var saved = values.get(key);
            if (saved != null && System.nanoTime() - saved.expires() < 0) return saved.value();
            existing = pending.putIfAbsent(key, created);
        }
        if (existing != null) {
            try {
                return existing.join();
            } catch (CompletionException failure) {
                if (failure.getCause() instanceof RuntimeException cause) throw cause;
                throw failure;
            }
        }
        try {
            V value = load.get();
            synchronized (this) {
                values.put(key, new Entry<>(value, System.nanoTime() + lifetime));
                if (values.size() > capacity) values.pollFirstEntry();
            }
            created.complete(value);
            return value;
        } catch (RuntimeException | Error failure) {
            created.completeExceptionally(failure);
            throw failure;
        } finally {
            synchronized (this) {
                pending.remove(key);
            }
        }
    }
}
