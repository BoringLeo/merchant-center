package cn.merchant.promoter.domain.gateway;

import java.time.Instant;
import java.util.List;

public interface PerformanceGateway {
    record Summary(long friendTotal, long joinedTotal, long friendToday, long joinedToday) {}
    record Detail(String merchantKey, String merchantName, String industryName, String staffId, Instant occurredAt) {}
    record MerchantLabel(String shortLabel, String prefix, int suffixSize) {
        public String format(String key) {
            int length = key.codePointCount(0, key.length());
            return length <= suffixSize ? shortLabel : prefix + key.substring(key.offsetByCodePoints(0, length - suffixSize));
        }
    }
    record Scope(String owner, boolean joined, Instant from, Instant until, String keyword, MerchantLabel label) {
        public boolean filtered() {
            return from != null || until != null || !keyword.isEmpty();
        }
    }
    record Anchor(Instant at, String key) {}

    Summary summary(String owner, Instant start, Instant end);
    long count(Scope scope);
    List<String> keysAt(Scope scope, Instant at);
    List<Detail> list(Scope scope, Anchor anchor, int limit, int offset);
}
