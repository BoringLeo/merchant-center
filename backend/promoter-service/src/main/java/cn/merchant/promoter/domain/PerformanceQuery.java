package cn.merchant.promoter.domain;

import cn.merchant.promoter.domain.gateway.PerformanceGateway.MerchantLabel;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Scope;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.List;

public record PerformanceQuery(String type, String period, String startDate, String endDate, String keyword,
                               int page, int pageSize, String cursor) {
    private static final MerchantLabel LABEL = new MerchantLabel("商家", "商家 ···", 4);
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public PerformanceQuery {
        keyword = keyword.strip();
        if (!List.of("friend", "joined").contains(type) || !List.of("total", "today").contains(period)
                || page < 1 || page > 100000 || pageSize < 1 || pageSize > 100 || keyword.length() > 128)
            throw new Problem(400, "筛选条件无效。");
        if (!cursor.isEmpty() && !cursor.matches("-?[0-9]{1,15}[.][0-9a-f]{64}")) throw invalidCursor();
    }

    public Scope scope(String owner, LocalDate today) {
        LocalDate start = date(startDate);
        LocalDate end = date(endDate);
        if (start != null && end != null && start.isAfter(end)) throw new Problem(400, "开始日期不能晚于结束日期。");
        if ("today".equals(period)) {
            if (start == null || start.isBefore(today)) start = today;
            if (end == null || end.isAfter(today)) end = today;
        }
        Instant from = start == null ? null : midnight(start);
        Instant until = end == null || end.equals(LocalDate.of(9999, 12, 31)) ? null : midnight(end.plusDays(1));
        return new Scope(owner, "joined".equals(type), from, until, keyword, LABEL);
    }

    private static LocalDate date(String text) {
        if (text.isEmpty()) return null;
        if (text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                var day = LocalDate.parse(text);
                if (day.getYear() >= 1000) return day;
            } catch (DateTimeParseException ignored) { }
        }
        throw new Problem(400, "请选择有效日期。");
    }

    public static Instant midnight(LocalDate day) {
        return day.atStartOfDay(ZONE).toInstant();
    }

    public Instant cursorTime() {
        return Instant.ofEpochMilli(Long.parseLong(cursor.substring(0, cursor.indexOf('.'))));
    }

    public static Problem invalidCursor() {
        return new Problem(400, "明细位置已失效，请下拉刷新。");
    }

    public String recordId(String owner, String key) {
        return digest(owner, type, key);
    }

    public String cursorFor(Instant at, String recordId) {
        return at.toEpochMilli() + "." + digest(recordId, period, startDate, endDate, keyword);
    }

    private static String digest(String... parts) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(hash.digest(String.join("\0", parts).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
