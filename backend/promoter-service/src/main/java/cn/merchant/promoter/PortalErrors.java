package cn.merchant.promoter;

import cn.merchant.common.Telemetry;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes=PortalController.class)
class PortalErrors {
    private final Telemetry telemetry;
    PortalErrors(Telemetry telemetry){this.telemetry=telemetry;}
    @ExceptionHandler(Problem.class)
    ResponseEntity<Map<String,String>> handle(Problem failure,HttpServletRequest req) {
        // The normal unauthenticated session probe is a status check, not a failed operation.
        if (!(failure.status==401 && "/api/me".equals(req.getRequestURI()))) {
            telemetry.log("error",failure.status>=500?"ERROR":"WARN",null,
                    req.getMethod()+" "+route(req)+" status="+failure.status+" reason="+failure.getMessage());
        }
        if (req.getRequestURI().startsWith("/auth/wechat/")) {
            req.getSession(true).setAttribute("loginNotice",failure.getMessage());
            return ResponseEntity.status(303).location(java.net.URI.create("/")).build();
        }
        return ResponseEntity.status(failure.status).contentType(org.springframework.http.MediaType.APPLICATION_JSON).body(Map.of("message",failure.getMessage(),"traceId",Telemetry.traceId(),"code",failure.code));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String,String>> invalid(Exception ignored,HttpServletRequest req) {
        return handle(new Problem(400,"请求参数格式无效。"),req);
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<Map<String,String>> unexpected(Exception ignored,HttpServletRequest req) {
        return handle(new Problem(500,"服务暂时不可用，请联系管理员并提供请求编号。"),req);
    }
    private String route(HttpServletRequest req) {
        Object pattern=req.getAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern==null?"promoter":pattern.toString();
    }
}
