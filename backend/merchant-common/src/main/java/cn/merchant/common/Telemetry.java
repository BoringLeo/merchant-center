package cn.merchant.common;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import cn.merchant.common.application.OperationalLog;
import org.springframework.stereotype.Component;

@Component
public class Telemetry {
    private static final Logger out = LoggerFactory.getLogger(Telemetry.class);
    private final OperationalLog log;
    private final String service;
    public Telemetry(OperationalLog log, @Value("${spring.application.name}") String service) {
        this.log = log;
        this.service = service;
    }
    public static String traceId() {
        String id = MDC.get("traceId");
        return id != null ? id : UUID.randomUUID().toString();
    }
    public static void withTrace(String trace, Runnable work) {
        String previous = MDC.get("traceId");
        try {
            MDC.put("traceId", trace);
            work.run();
        } finally {
            if (previous == null) MDC.remove("traceId"); else MDC.put("traceId", previous);
        }
    }
    // Callers pass controlled labels and internal identifiers, never HTTP bodies or query strings.
    public void log(String event, String level, String entity, String detail) {
        String id = traceId();
        String note = clean(detail, 512);
        String key = clean(entity, 128);
        try {
            log.append(service, clean(event,64), clean(level,12), id, key, note);
        } catch (org.springframework.dao.DataAccessException error) {
            out.warn("service={} event=telemetry.write.failed trace={} exception={}",service,id,error.getClass().getSimpleName());
        }
        out.info("service={} event={} level={} trace={} entity={} detail={}", service, event, level, id, key, note);
    }
    private static String clean(String s, int length) {
        if (s == null) return "";
        String normalized = s.replaceAll("[\\p{Cntrl}]", " ");
        return normalized.substring(0,Math.min(normalized.length(), length));
    }
}
