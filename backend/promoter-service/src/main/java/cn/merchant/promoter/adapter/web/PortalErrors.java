package cn.merchant.promoter.adapter.web;

import cn.merchant.common.Telemetry;
import cn.merchant.promoter.domain.Problem;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;

@RestControllerAdvice(assignableTypes = PortalController.class)
public class PortalErrors {
    private final Telemetry telemetry;

    public PortalErrors(Telemetry telemetry) {
        this.telemetry = telemetry;
    }

    @ExceptionHandler(Problem.class)
    ResponseEntity<Map<String, String>> handle(Problem failure, HttpServletRequest request) {
        String path = request.getRequestURI();
        if (!(failure.status == 401 && "/api/me".equals(path))) {
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String route = pattern == null ? "promoter" : pattern.toString();
            telemetry.log("error", failure.status >= 500 ? "ERROR" : "WARN", null,
                    request.getMethod() + " " + route + " status=" + failure.status + " reason=" + failure.getMessage());
        }
        if (path.startsWith("/auth/wechat/")) {
            request.getSession(true).setAttribute("loginNotice", failure.getMessage());
            return ResponseEntity.status(303).location(URI.create("/")).build();
        }
        return ResponseEntity.status(failure.status).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("message", failure.getMessage(), "traceId", Telemetry.traceId(), "code", failure.code));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> invalid(Exception ignored, HttpServletRequest request) {
        return handle(new Problem(400, "请求参数格式无效。"), request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String, String>> unexpected(Exception ignored, HttpServletRequest request) {
        return handle(new Problem(500, "服务暂时不可用，请联系管理员并提供请求编号。"), request);
    }
}
