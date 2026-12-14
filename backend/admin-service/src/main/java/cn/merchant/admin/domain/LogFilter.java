package cn.merchant.admin.domain;

import static cn.merchant.common.domain.BusinessException.invalid;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

public record LogFilter(ReportWindow window, String service, String level, String exactEvent,
                        String eventPattern, String tracePattern, String keywordPattern) {
    public static final List<String> SERVICES = List.of("promoter-service", "callback-service", "admin-service");
    public static final List<String> ERRORS = List.of("WARN", "ERROR");

    public static LogFilter recent(int hours, Instant until, String service) {
        var window = ReportWindow.hours(hours, until);
        if (!"all".equals(service) && !SERVICES.contains(service)) throw invalid("未知服务来源");
        return new LogFilter(window, "all".equals(service) ? null : service, null, null, null, null, null);
    }

    public LogFilter search(String level, String event, boolean exact, String trace, String q) {
        if (!level.isEmpty() && !List.of("INFO", "WARN", "ERROR", "DEBUG").contains(level)) {
            throw invalid("未知日志级别");
        }
        if (exact && (event.isBlank() || event.length() > 64)) throw invalid("请指定有效的事件名");
        return new LogFilter(window, service, level.isEmpty() ? null : level, exact ? event : null,
                exact ? null : pattern(event), pattern(trace), pattern(q));
    }

    private static String pattern(String supplied) {
        String term = supplied.trim().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) return null;
        if (term.length() > 160) throw invalid("搜索词过长");
        return "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}
