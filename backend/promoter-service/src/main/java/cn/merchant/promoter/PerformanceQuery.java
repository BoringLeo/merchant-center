package cn.merchant.promoter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;

record PerformanceQuery(String type, String period, String startDate, String endDate, String keyword,
                        int page, int pageSize, String cursor) {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZONE);
    private static final String FRIENDS = " FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key ";
    private static final String JOINED = """
            JOIN mc_joined j ON j.merchant_key=f.merchant_key
                AND TRIM(c.group_id)<>'' AND j.group_id=c.group_id AND j.joined_at>=f.added_at
            """;
    private static final String OWNER = " WHERE c.promoter_id=? ";
    private static final String LABEL = """
            CASE WHEN CHAR_LENGTH(f.merchant_key)<5 THEN '商家'
                 ELSE CONCAT('商家 ···',RIGHT(f.merchant_key,4)) END
            """;

    PerformanceQuery {
        keyword = keyword.strip();
        if (!List.of("friend","joined").contains(type) || !List.of("total","today").contains(period)
                || page<1 || page>100000 || pageSize<1 || pageSize>100 || keyword.length()>128)
            throw new Problem(400,"筛选条件无效。");
        if (!cursor.isEmpty() && !cursor.matches("-?[0-9]{1,15}[.][0-9a-f]{64}")) throw invalidCursor();
    }

    private static LocalDate date(String text) {
        if (text.isEmpty()) return null;
        if (text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                var day = LocalDate.parse(text);
                if (day.getYear()>=1000) return day;
            } catch (DateTimeParseException ignored) { }
        }
        throw new Problem(400,"请选择有效日期。");
    }

    private static Timestamp midnight(LocalDate date) {
        return Timestamp.from(date.atStartOfDay(ZONE).toInstant());
    }

    Map<String,Object> load(JdbcTemplate db, String owner, boolean extended) {
        LocalDate start = date(startDate), end = date(endDate), today = LocalDate.now(ZONE);
        if (start!=null && end!=null && start.isAfter(end)) throw new Problem(400,"开始日期不能晚于结束日期。");
        var dayStart = midnight(today);
        var dayEnd = midnight(today.plusDays(1));
        // The four overview counts always describe the logged-in promoter, independent of the list filters.
        var summary = db.queryForObject("""
                SELECT COUNT(f.merchant_key), COUNT(j.merchant_key),
                       COUNT(CASE WHEN f.added_at>=? AND f.added_at<? THEN 1 END),
                       COUNT(CASE WHEN j.joined_at>=? AND j.joined_at<? THEN 1 END)
                """ + FRIENDS + " LEFT " + JOINED + OWNER, (rs,n) -> Map.of(
                "friendTotal",rs.getLong(1),"joinedTotal",rs.getLong(2),
                "friendToday",rs.getLong(3),"joinedToday",rs.getLong(4)),
                dayStart,dayEnd,dayStart,dayEnd,owner);
        if ("today".equals(period)) {
            if (start==null || start.isBefore(today)) start=today;
            if (end==null || end.isAfter(today)) end=today;
        }
        try {
            return list(db,owner,summary,start,end,extended,true);
        } catch (BadSqlGrammarException e) {
            // During a rolling upgrade only the missing optional table (MySQL) permits a retry.
            if (!"42S02".equals(e.getSQLException().getSQLState())) throw e;
            return list(db,owner,summary,start,end,extended,false);
        }
    }

    private Map<String,Object> list(JdbcTemplate db, String owner, Map<String,Long> summary, LocalDate start,
                                    LocalDate end, boolean extended, boolean profiles) {
        boolean joined = "joined".equals(type);
        String time = joined ? "j.joined_at" : "f.added_at";
        String name = profiles ? "COALESCE(TRIM(m.display_name),'')" : "''";
        String from = FRIENDS + (joined ? JOINED : "") + " JOIN mc_industry i ON i.code=c.industry_code "
                + (profiles ? " LEFT JOIN mc_merchant_profile m ON m.merchant_key=f.merchant_key " : "") + OWNER;
        var args = new ArrayList<Object>();
        args.add(owner);
        if (start!=null) {
            from+=" AND "+time+">=?";
            args.add(midnight(start));
        }
        if (end!=null && !LocalDate.of(9999,12,31).equals(end)) {
            from+=" AND "+time+"<?";
            args.add(midnight(end.plusDays(1)));
        }
        if (!keyword.isEmpty()) {
            // LOCATE treats '%' and '_' literally. Never search the hidden part of a merchant key.
            from+=" AND (LOCATE(LOWER(?),LOWER("+name+"))>0 OR LOCATE(LOWER(?),LOWER("+LABEL+"))>0)";
            args.add(keyword);
            args.add(keyword);
        }
        long total = start==null && end==null && keyword.isEmpty() ? summary.get(type+"Total")
                : db.queryForObject("SELECT COUNT(*)"+from,Long.class,args.toArray());
        int offset = (page-1)*pageSize;
        if (!cursor.isEmpty()) {
            Timestamp at = new Timestamp(Long.parseLong(cursor.substring(0,cursor.indexOf('.'))));
            String key = anchor(db,owner,from,time,args,at);
            from+=" AND ("+time+"<? OR ("+time+"=? AND f.merchant_key>?))";
            args.add(at);
            args.add(at);
            args.add(key);
            offset=0;
        }
        args.add(pageSize+1);
        args.add(offset);
        record Row(Map<String,String> item, Timestamp at, String id) {}
        var rows = db.query("SELECT f.merchant_key,"+LABEL+" AS merchant_label,"+name+" AS merchant_name,"
                        +"i.name,c.staff_id,"+time+" AS occurred_at"+from
                        +" ORDER BY occurred_at DESC,f.merchant_key ASC LIMIT ? OFFSET ?", (rs,n) -> {
            Timestamp at = rs.getTimestamp("occurred_at");
            String id = recordId(owner,rs.getString("merchant_key"));
            var item = new java.util.HashMap<String,String>();
            item.put("merchantLabel",rs.getString("merchant_label"));
            item.put("industryName",rs.getString("name"));
            item.put("staffId",rs.getString("staff_id"));
            item.put("occurredAt",CLOCK.format(at.toInstant()));
            if (extended) {
                item.put("merchantName",rs.getString("merchant_name"));
                item.put("recordId",id);
            }
            return new Row(item,at,id);
        },args.toArray());
        boolean more = rows.size()>pageSize;
        String next = "";
        if (more) {
            var last = rows.get(pageSize-1);
            next = cursorFor(last.at(),last.id());
        }
        return Map.of("summary",summary,"items",rows.stream().limit(pageSize).map(Row::item).toList(),
                "page",page,"total",total,"pageSize",pageSize,"hasMore",more,"nextCursor",next);
    }

    // Resolve only the timestamp tie group under the same filters and session scope. The client
    // never receives the raw merchant key, even when pages divide a batch at the same millisecond.
    private String anchor(JdbcTemplate db, String owner, String from, String time, List<Object> args, Timestamp at) {
        var lookup = new ArrayList<>(args);
        lookup.add(at);
        return db.query("SELECT f.merchant_key"+from+" AND "+time+"=?", rs -> {
            while (rs.next()) {
                String key = rs.getString(1);
                if (cursor.equals(cursorFor(at,recordId(owner,key)))) return key;
            }
            throw invalidCursor();
        },lookup.toArray());
    }

    private static Problem invalidCursor() {
        return new Problem(400,"明细位置已失效，请下拉刷新。");
    }

    private String recordId(String owner, String key) {
        return digest(owner,type,key);
    }

    private String cursorFor(Timestamp at, String id) {
        return at.getTime()+"."+digest(id,period,startDate,endDate,keyword);
    }

    private static String digest(String... parts) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(hash.digest(String.join("\0",parts).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
