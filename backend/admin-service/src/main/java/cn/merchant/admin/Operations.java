package cn.merchant.admin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
class Operations {
    private static final List<String> SERVICES = List.of("promoter-service", "callback-service", "admin-service");
    private static final int PAGE_SIZE = 40;
    private final JdbcTemplate db;

    Operations(JdbcTemplate db) { this.db = db; }

    record LogRow(long id, String service, String event, String level, String trace, String entity, String detail, Instant createdAt) {}
    record ServiceRow(String name, long events, long errors, Instant lastSeen) {}
    record Traffic(long requests, long events, long errors) {}
    record Business(long claims, long channels, long friends, long joined) {}
    record Snapshot(Instant asOf, Traffic traffic, Business business, Map<String,Long> activity, List<Long> trend, List<ServiceRow> services, List<LogRow> exceptions) {}
    record EventPage(Instant asOf, List<LogRow> items, boolean hasMore) {}
    record ChannelRow(Instant at, String channel, String promoter, String promoterName, String industry,
                      String industryName, String staff, String groupId, String status, String request) {}
    record ChannelPage(Instant asOf, List<ChannelRow> items, boolean hasMore) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    @GetMapping("/dashboard")
    Snapshot overview(@RequestParam(defaultValue="24") int hours, @RequestParam(defaultValue="all") String service,
                      @RequestAttribute("adminMenus") List<String> menus) {
        boolean elevated = menus.contains("monitor");
        if (!elevated && !"all".equals(service)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅超级管理员可查看服务监控");
        }
        return dashboard(hours, service, elevated, menus.contains("events"));
    }

    Snapshot dashboard(int hours, String service) { return dashboard(hours, service, true, true); }

    private Snapshot dashboard(int hours, String service, boolean elevated, boolean showEvents) {
        Instant now = Instant.now();
        Query filter = new Query(hours, now, service);
        Business business = business(filter);
        if (!elevated) {
            return new Snapshot(now,null,business,activity(filter),List.of(),List.of(),List.of());
        }
        Traffic traffic = db.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN event_name='http.request' THEN 1 ELSE 0 END),0) AS requests,
                       COUNT(*) AS events,
                       COALESCE(SUM(CASE WHEN level IN ('WARN','ERROR') THEN 1 ELSE 0 END),0) AS errors
                FROM mc_log
                """ + filter.where, (r, n) -> new Traffic(r.getLong(1), r.getLong(2), r.getLong(3)), filter.args.toArray());
        Map<String,ServiceRow> seen = new HashMap<>();
        db.query("""
                SELECT service_name,COUNT(*) AS events,
                       SUM(CASE WHEN level IN ('WARN','ERROR') THEN 1 ELSE 0 END) AS errors,MAX(created_at) AS latest
                FROM mc_log
                """ + filter.where + " GROUP BY service_name", (ResultSet r) -> {
            seen.put(r.getString("service_name"), new ServiceRow(r.getString("service_name"), r.getLong("events"), r.getLong("errors"), instant(r,"latest")));
        }, filter.args.toArray());
        List<ServiceRow> services = SERVICES.stream().filter(s -> "all".equals(service) || s.equals(service))
                .map(s -> seen.getOrDefault(s, new ServiceRow(s,0,0,null))).toList();
        Query exceptions = new Query(hours,now,service);
        exceptions.where.append(" AND level IN ('WARN','ERROR')");
        List<LogRow> recent = showEvents ? selectEvents(exceptions, 6, 0) : List.of();
        return new Snapshot(now,traffic,business,activity(filter),trend(filter),services,recent);
    }

    private Business business(Query filter) {
        return db.queryForObject("""
                SELECT (SELECT COUNT(*) FROM mc_claim WHERE created_at BETWEEN ? AND ?) AS claims,
                       (SELECT COUNT(*) FROM mc_channel WHERE created_at BETWEEN ? AND ?) AS channels,
                       (SELECT COUNT(*) FROM mc_friend WHERE added_at BETWEEN ? AND ?) AS friends,
                       (SELECT COUNT(*) %s WHERE j.joined_at BETWEEN ? AND ?) AS joined
                """.formatted(Conversions.QUALIFIED_JOINS), (r,n) -> new Business(r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4)),
                filter.from,filter.to,filter.from,filter.to,filter.from,filter.to,filter.from,filter.to);
    }

    @GetMapping("/dashboard/details")
    ChannelPage details(@RequestParam String type, @RequestParam(defaultValue="24") int hours,
                        @RequestParam(defaultValue="0") int offset, @RequestParam(required=false) Instant until) {
        if (!List.of("claims","channels").contains(type)) throw invalid("未知推广指标");
        if (offset < 0 || offset > 100_000) throw invalid("明细页码超出范围");
        Instant now = Instant.now();
        Instant asOf = until == null || until.isAfter(now) ? now : until;
        Query range = new Query(hours, asOf, "all");
        // A claim can reuse an older channel. Filter and order by the selected fact's own timestamp and key.
        boolean claims = "claims".equals(type);
        String source = claims ? "mc_claim a JOIN mc_channel c ON c.channel_key=a.channel_key" : "mc_channel c";
        String fact = claims ? "a" : "c";
        String order = claims ? "a.promoter_id,a.request_key" : "c.channel_key";
        List<ChannelRow> rows = db.query("""
                SELECT %1$s.created_at,%1$s.request_key,c.channel_key,%1$s.promoter_id,p.display_name,
                       c.industry_code,i.name,c.staff_id,c.group_id,c.provision_status
                FROM %2$s
                LEFT JOIN mc_promoter p ON p.id=%1$s.promoter_id
                JOIN mc_industry i ON i.code=c.industry_code
                WHERE %1$s.created_at BETWEEN ? AND ?
                ORDER BY %1$s.created_at DESC,%3$s LIMIT ? OFFSET ?
                """.formatted(fact,source,order), (r,n) -> new ChannelRow(instant(r,"created_at"),r.getString("channel_key"),
                r.getString("promoter_id"),r.getString("display_name"),r.getString("industry_code"),r.getString("name"),
                r.getString("staff_id"),r.getString("group_id"),r.getString("provision_status"),Management.mask(r.getString("request_key"))),
                range.from,range.to,PAGE_SIZE+1,offset);
        return new ChannelPage(asOf,rows.stream().limit(PAGE_SIZE).toList(),rows.size()>PAGE_SIZE);
    }

    private Map<String,Long> activity(Query filter) {
        Map<String,Long> counts = new LinkedHashMap<>();
        for (String name : List.of("visit","login","industry_select","pitch_copy","claim")) counts.put(name,0L);
        db.query("""
                SELECT event_name,COUNT(*) AS total FROM mc_log
                WHERE service_name='promoter-service' AND created_at BETWEEN ? AND ?
                  AND event_name IN ('visit','login','industry_select','pitch_copy','claim')
                GROUP BY event_name
                """,(ResultSet r)->{ counts.put(r.getString("event_name"),r.getLong("total")); }, filter.from,filter.to);
        return counts;
    }

    private List<Long> trend(Query filter) {
        int buckets = 12;
        long interval = (filter.to.getTime()-filter.from.getTime())/buckets;
        StringBuilder expression = new StringBuilder("CASE ");
        List<Object> args = new ArrayList<>();
        for (int i=1;i<buckets;i++) {
            expression.append("WHEN created_at < ? THEN ").append(i-1).append(" ");
            args.add(new Timestamp(filter.from.getTime()+i*interval));
        }
        expression.append("ELSE ").append(buckets-1).append(" END");
        args.addAll(filter.args);
        List<Long> counts = new ArrayList<>(Collections.nCopies(buckets,0L));
        db.query("SELECT "+expression+" AS slot, COUNT(*) AS total FROM mc_log "+filter.where+" GROUP BY slot",
                (ResultSet r)->{ counts.set(r.getInt("slot"),r.getLong("total")); },args.toArray());
        return counts;
    }

    @SuperAdminOnly
    @GetMapping("/events")
    EventPage events(@RequestParam(defaultValue="24") int hours, @RequestParam(defaultValue="all") String service,
                     @RequestParam(defaultValue="") String event, @RequestParam(defaultValue="") String trace,
                     @RequestParam(defaultValue="") String level, @RequestParam(defaultValue="") String q,
                     @RequestParam(defaultValue="0") int offset, @RequestParam(required=false) Instant until,
                     @RequestParam(defaultValue="false") boolean exact) {
        if (offset < 0 || offset > 100_000) throw invalid("日志页码超出范围");
        Instant now = Instant.now();
        Instant asOf = until == null || until.isAfter(now) ? now : until;
        Query filter = new Query(hours,asOf,service);
        if (!level.isEmpty()) {
            if (!List.of("INFO","WARN","ERROR","DEBUG").contains(level)) throw invalid("未知日志级别");
            filter.where.append(" AND level=?");
            filter.args.add(level);
        }
        if (exact) {
            if (event.isBlank() || event.length() > 64) throw invalid("请指定有效的事件名");
            filter.where.append(" AND event_name=?");
            filter.args.add(event);
        } else {
            filter.search(event, List.of("event_name"));
        }
        filter.search(trace, List.of("trace_id"));
        filter.search(q, List.of("event_name","detail","entity_key","trace_id","service_name"));
        List<LogRow> items = selectEvents(filter, PAGE_SIZE+1,offset);
        return new EventPage(asOf,items.stream().limit(PAGE_SIZE).toList(),items.size()>PAGE_SIZE);
    }

    private List<LogRow> selectEvents(Query filter, int limit, int offset) {
        List<Object> params = new ArrayList<>(filter.args);
        params.add(limit); params.add(offset);
        return db.query("SELECT id,service_name,event_name,level,trace_id,entity_key,detail,created_at FROM mc_log "
                + filter.where + " ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?", (r,n) ->
                new LogRow(r.getLong("id"),r.getString("service_name"),r.getString("event_name"),r.getString("level"),
                        r.getString("trace_id"),r.getString("entity_key"),r.getString("detail"),instant(r,"created_at")), params.toArray());
    }

    static Instant instant(ResultSet r, String field) throws SQLException {
        Timestamp t = r.getTimestamp(field);
        return t == null ? null : t.toInstant();
    }

    static ResponseStatusException invalid(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }

    private static final class Query {
        final StringBuilder where = new StringBuilder(" WHERE created_at BETWEEN ? AND ? ");
        final List<Object> args = new ArrayList<>();
        final Timestamp from, to;

        Query(int hours, Instant now, String service) {
            if (hours < 1 || hours > 720) throw invalid("时间范围请选 1 至 720 小时");
            from = Timestamp.from(now.minus(hours, ChronoUnit.HOURS)); to = Timestamp.from(now);
            args.add(from); args.add(to);
            if (!"all".equals(service)) {
                if (!SERVICES.contains(service)) throw invalid("未知服务来源");
                where.append(" AND service_name=?");
                args.add(service);
            }
        }

        void search(String supplied, List<String> fields) {
            String term = supplied.trim().toLowerCase(Locale.ROOT);
            if (term.isEmpty()) return;
            if (term.length() > 160) throw invalid("搜索词过长");
            String pattern = "%" + term.replace("!","!!").replace("%","!%").replace("_","!_") + "%";
            List<String> expressions = new ArrayList<>();
            for (String field : fields) {
                expressions.add("LOWER(" + field + ") LIKE ? ESCAPE '!'");
                args.add(pattern);
            }
            where.append(" AND (").append(String.join(" OR ", expressions)).append(")");
        }
    }
}
