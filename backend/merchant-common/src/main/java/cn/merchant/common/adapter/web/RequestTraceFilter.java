package cn.merchant.common.adapter.web;

import cn.merchant.common.Telemetry;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class RequestTraceFilter extends OncePerRequestFilter {
    private final Telemetry telemetry;
    private final String service;
    public RequestTraceFilter(Telemetry telemetry, @Value("${spring.application.name}") String service) {
        this.telemetry = telemetry;
        this.service = service;
    }
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String trace = UUID.randomUUID().toString();
        String supplied = req.getHeader("X-Trace-Id");
        if (supplied != null && supplied.matches("[A-Za-z0-9_-]{8,64}")) trace = supplied;
        MDC.put("traceId", trace);
        res.setHeader("X-Trace-Id",trace);
        long start = System.nanoTime();
        boolean failed = true;
        try {
            chain.doFilter(req,res);
            failed = false;
        } finally {
            try {
                int status = failed ? 500 : res.getStatus();
                boolean normalSessionProbe = status == 401 && "/api/me".equals(req.getRequestURI());
                boolean problem = status >= 400 && !normalSessionProbe;
                String uri = req.getRequestURI();
                boolean businessRequest = uri.startsWith("/api/") || uri.startsWith("/wecom/") || uri.startsWith("/auth/");
                boolean dashboardRead = service.equals("admin-service") && req.getMethod().equals("GET");
                if (businessRequest && (!dashboardRead || problem)) {
                    Object route = req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                    String template = route instanceof String ? (String)route : "unmatched";
                    long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start);
                    String detail = req.getMethod()+" "+template+" status="+status+" timeMs="+ms;
                    telemetry.log("http.request",status>=500?"ERROR":problem?"WARN":"INFO","", detail);
                }
            } finally { MDC.remove("traceId"); }
        }
    }
}
