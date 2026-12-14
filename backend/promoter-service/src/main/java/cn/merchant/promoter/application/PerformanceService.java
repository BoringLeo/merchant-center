package cn.merchant.promoter.application;

import cn.merchant.promoter.domain.PerformanceQuery;
import cn.merchant.promoter.domain.gateway.PerformanceGateway;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Anchor;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Detail;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Scope;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PerformanceService {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(PerformanceQuery.ZONE);
    private final PerformanceGateway records;

    public PerformanceService(PerformanceGateway records) {
        this.records = records;
    }

    public Map<String, Object> performance(String id, PerformanceQuery query) {
        return load(id, query, true);
    }

    // Existing Java callers receive the original four-field rows.
    public Map<String, Object> performance(String id, String type, int page) {
        return load(id, new PerformanceQuery(type, "total", "", "", "", page, 20, ""), false);
    }

    private Map<String, Object> load(String id, PerformanceQuery query, boolean extended) {
        LocalDate today = LocalDate.now(PerformanceQuery.ZONE);
        Scope scope = query.scope(id, today);
        // Dashboard totals cover the entire account, independently of detail filters.
        var totals = records.summary(id, PerformanceQuery.midnight(today), PerformanceQuery.midnight(today.plusDays(1)));
        var summary = Map.of("friendTotal", totals.friendTotal(), "joinedTotal", totals.joinedTotal(),
                "friendToday", totals.friendToday(), "joinedToday", totals.joinedToday());
        long total = scope.filtered() ? records.count(scope) : summary.get(query.type() + "Total");
        int size = query.pageSize();
        Anchor anchor = query.cursor().isEmpty() ? null : anchor(scope, query);
        int offset = anchor == null ? (query.page() - 1) * size : 0;
        var rows = records.list(scope, anchor, size + 1, offset);
        boolean more = rows.size() > size;
        String next = "";
        if (more) {
            var last = rows.get(size - 1);
            next = query.cursorFor(last.occurredAt(), query.recordId(id, last.merchantKey()));
        }
        var items = rows.stream().limit(size).map(row -> item(row, query, scope, extended)).toList();
        return Map.of("summary", summary, "items", items, "page", query.page(), "total", total,
                "pageSize", size, "hasMore", more, "nextCursor", next);
    }

    private Anchor anchor(Scope scope, PerformanceQuery query) {
        // Resolve only the timestamp tie group under the same filters and account.
        var at = query.cursorTime();
        String key = records.keysAt(scope, at).stream()
                .filter(k -> query.cursor().equals(query.cursorFor(at, query.recordId(scope.owner(), k))))
                .findFirst().orElseThrow(PerformanceQuery::invalidCursor);
        return new Anchor(at, key);
    }

    private Map<String, String> item(Detail row, PerformanceQuery query, Scope scope, boolean extended) {
        var item = new HashMap<String, String>();
        String key = row.merchantKey();
        item.put("merchantLabel", scope.label().format(key));
        item.put("industryName", row.industryName());
        item.put("staffId", row.staffId());
        item.put("occurredAt", CLOCK.format(row.occurredAt()));
        if (extended) {
            item.put("merchantName", row.merchantName());
            item.put("recordId", query.recordId(scope.owner(), key));
        }
        return item;
    }
}
