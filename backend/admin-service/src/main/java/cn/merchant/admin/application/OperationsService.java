package cn.merchant.admin.application;

import cn.merchant.admin.domain.LogFilter;
import cn.merchant.admin.domain.Masking;
import cn.merchant.admin.domain.ReportWindow;
import cn.merchant.admin.domain.gateway.OperationsGateway;
import cn.merchant.admin.domain.gateway.OperationsGateway.*;
import cn.merchant.common.domain.BusinessException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.merchant.common.domain.BusinessException.invalid;

@Service
public class OperationsService {
    private static final int PAGE_SIZE = 40;
    private static final int BUCKETS = 12;
    private static final List<String> ACTIVITY = List.of("visit", "login", "industry_select", "pitch_copy", "claim");
    private final OperationsGateway gateway;

    public OperationsService(OperationsGateway gateway) {
        this.gateway = gateway;
    }

    public record Snapshot(Instant asOf, Traffic traffic, Business business, Map<String,Long> activity,
                           List<Long> trend, List<ServiceRow> services, List<LogRow> exceptions) {}
    public record EventPage(Instant asOf, List<LogRow> items, boolean hasMore) {}
    public record ChannelRow(Instant at, String channel, String promoter, String promoterName, String industry,
                             String industryName, String staff, String groupId, String status, String request) {
        static ChannelRow from(ChannelFact fact) {
            return new ChannelRow(fact.at(), fact.channel(), fact.promoter(), fact.promoterName(), fact.industry(),
                    fact.industryName(), fact.staff(), fact.groupId(), fact.status(), Masking.mask(fact.requestKey()));
        }
    }
    public record ChannelPage(Instant asOf, List<ChannelRow> items, boolean hasMore) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot dashboard(int hours, String service, List<String> menus) {
        boolean elevated = menus.contains("monitor");
        if (!elevated && !"all".equals(service)) {
            throw new BusinessException(403, "仅超级管理员可查看服务监控");
        }
        var filter = LogFilter.recent(hours, null, service);
        var window = filter.window();
        var business = gateway.business(window);
        Map<String,Long> activity = new LinkedHashMap<>();
        ACTIVITY.forEach(name -> activity.put(name, 0L));
        gateway.activity(window, "promoter-service", ACTIVITY).forEach(row -> activity.put(row.event(), row.total()));
        if (!elevated) {
            return new Snapshot(window.asOf(), null, business, activity, List.of(), List.of(), List.of());
        }

        Map<String,ServiceRow> seen = new HashMap<>();
        gateway.services(filter, LogFilter.ERRORS).forEach(row -> seen.put(row.name(), row));
        var services = LogFilter.SERVICES.stream().filter(s -> filter.service() == null || s.equals(filter.service()))
                .map(s -> seen.getOrDefault(s, new ServiceRow(s, 0, 0, null))).toList();
        List<LogRow> recent = menus.contains("events") ? gateway.events(filter, LogFilter.ERRORS, 6, 0) : List.of();
        return new Snapshot(window.asOf(), gateway.traffic(filter, LogFilter.ERRORS), business, activity,
                trend(filter), services, recent);
    }

    private List<Long> trend(LogFilter filter) {
        long start = filter.window().from().toEpochMilli();
        long interval = (filter.window().asOf().toEpochMilli() - start) / BUCKETS;
        List<Instant> boundaries = IntStream.range(1, BUCKETS)
                .mapToObj(i -> Instant.ofEpochMilli(start + i * interval)).toList();
        List<Long> counts = new ArrayList<>(Collections.nCopies(BUCKETS, 0L));
        gateway.trend(filter, boundaries, BUCKETS - 1).forEach(row -> counts.set(row.slot(), row.total()));
        return counts;
    }

    public ChannelPage details(String type, int hours, int offset, Instant until) {
        if (!List.of("claims", "channels").contains(type)) throw invalid("未知推广指标");
        if (offset < 0 || offset > 100_000) throw invalid("明细页码超出范围");
        ReportWindow range = ReportWindow.hours(hours, until);
        // A new claim can reuse an older channel. Each metric has its own time and ordering key.
        List<ChannelFact> rows = "claims".equals(type)
                ? gateway.claims(range, PAGE_SIZE + 1, offset)
                : gateway.channels(range, PAGE_SIZE + 1, offset);
        return new ChannelPage(range.asOf(), rows.stream().limit(PAGE_SIZE).map(ChannelRow::from).toList(),
                rows.size() > PAGE_SIZE);
    }

    public EventPage events(int hours, String service, String event, String trace, String level, String q,
                            int offset, Instant until, boolean exact) {
        if (offset < 0 || offset > 100_000) throw invalid("日志页码超出范围");
        var filter = LogFilter.recent(hours, until, service).search(level, event, exact, trace, q);
        var items = gateway.events(filter, List.of(), PAGE_SIZE + 1, offset);
        return new EventPage(filter.window().asOf(), items.stream().limit(PAGE_SIZE).toList(), items.size() > PAGE_SIZE);
    }
}
