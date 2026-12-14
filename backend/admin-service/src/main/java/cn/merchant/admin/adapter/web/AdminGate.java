package cn.merchant.admin.adapter.web;

import cn.merchant.admin.domain.AdminRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Component
public class AdminGate implements HandlerInterceptor, WebMvcConfigurer {
    private final AdminSessions sessions;

    public AdminGate(AdminSessions sessions) {
        this.sessions = sessions;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/admin/**")
                .excludePathPatterns("/api/admin/session", "/api/admin/login");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("Cache-Control", "no-store");
        var session = request.getSession(false);
        var identity = sessions.current(session);
        if (identity == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录");
        }
        if (!AdminRole.SUPER.equals(identity.account().role()) && handler instanceof HandlerMethod method
                && (method.getBeanType().isAnnotationPresent(SuperAdminOnly.class)
                    || method.hasMethodAnnotation(SuperAdminOnly.class))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅超级管理员可访问");
        }
        if (!"GET".equals(request.getMethod())
                && !match(AdminSessions.csrf(session), request.getHeader("X-CSRF-Token"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "会话校验失败，请刷新后重试");
        }
        checkMenu(request, identity.menus());
        return true;
    }

    private static boolean match(String expected, String supplied) {
        return expected != null && supplied != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    // Match Spring's selected endpoint, never a client-provided path or menu name.
    private static void checkMenu(HttpServletRequest request, List<String> keys) {
        Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = matched == null ? "" : matched.toString();
        if (path.equals("/api/admin/logout") || path.equals("/api/admin/password")) return;
        boolean allowed = switch (path) {
            case "/api/admin/roles", "/api/admin/accounts", "/api/admin/accounts/{id}",
                 "/api/admin/accounts/{id}/password" -> keys.contains("accounts");
            case "/api/admin/promoters", "/api/admin/promoters/{id}", "/api/admin/promoter-accounts/search",
                 "/api/admin/promoter-accounts/{id}", "/api/admin/promoter-accounts/{id}/performance" -> keys.contains("promoters");
            case "/api/admin/industries" -> keys.contains("industries") || ("GET".equals(request.getMethod())
                    && (keys.contains("welcome") || keys.contains("promotions")));
            case "/api/admin/industries/{code}" -> keys.contains("industries");
            case "/api/admin/promotions", "/api/admin/promotions/{id}", "/api/admin/promotions/{id}/default" -> keys.contains("promotions");
            case "/api/admin/staff-options" -> keys.contains("promotions") || keys.contains("welcome") || keys.contains("promoters");
            case "/api/admin/welcome", "/api/admin/welcome/templates", "/api/admin/welcome/staff",
                 "/api/admin/welcome/batch", "/api/admin/welcome/defaults/{code}" -> keys.contains("welcome");
            case "/api/admin/conversions", "/api/admin/conversion-options" -> keys.contains("conversions");
            case "/api/admin/dashboard/details" -> keys.contains("overview");
            case "/api/admin/dashboard" -> keys.contains(request.getParameter("service") == null ? "overview" : "monitor");
            case "/api/admin/events" -> keys.contains("events");
            default -> false;
        };
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前账号无此菜单权限");
        request.setAttribute("adminMenus", keys);
    }
}
