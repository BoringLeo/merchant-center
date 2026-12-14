package cn.merchant.admin;

import java.lang.annotation.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import cn.merchant.common.Telemetry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Target({ElementType.TYPE,ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@interface SuperAdminOnly {}

@Component
class AdminGate implements HandlerInterceptor, WebMvcConfigurer {
    private final Predicate<HttpSession> valid;
    private final AdminPermissions permissions;

    @Autowired
    AdminGate(AdminAccounts accounts, AdminPermissions permissions) { this(accounts::valid, permissions); }
    AdminGate(Predicate<HttpSession> valid, AdminPermissions permissions) {
        this.valid = valid;
        this.permissions = permissions;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/admin/**")
                .excludePathPatterns("/api/admin/session", "/api/admin/login");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("Cache-Control", "no-store");
        HttpSession session = request.getSession(false);
        if (session == null || !valid.test(session)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录");
        }
        boolean elevated = AdminAccounts.SUPER.equals(session.getAttribute("adminRole"));
        if (!elevated && handler instanceof HandlerMethod method
                && (method.getBeanType().isAnnotationPresent(SuperAdminOnly.class)
                    || method.hasMethodAnnotation(SuperAdminOnly.class))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅超级管理员可访问");
        }
        if (!"GET".equals(request.getMethod())
                && !AdminAccess.match((String)session.getAttribute("csrf"), request.getHeader("X-CSRF-Token"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "会话校验失败，请刷新后重试");
        }
        permissions.check(request, session, handler);
        return true;
    }
}

@RestController
@RequestMapping("/api/admin")
class AdminAccess {
    private final Telemetry telemetry;
    private final AdminAccounts accounts;
    private final AdminPermissions permissions;

    AdminAccess(Telemetry telemetry, AdminAccounts accounts, AdminPermissions permissions) {
        this.telemetry = telemetry;
        this.accounts = accounts;
        this.permissions = permissions;
    }

    record Login(String username, String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    record ChangePassword(String currentPassword, String password) {
        @Override public String toString() { return "ChangePassword[redacted]"; }
    }
    record SessionInfo(boolean authenticated, String username, String csrfToken,
                       String role, String name, boolean managed, boolean hasPassword, List<String> menus) {}

    @GetMapping("/session")
    SessionInfo info(HttpServletRequest req, HttpServletResponse res) {
        res.setHeader("Cache-Control", "no-store");
        HttpSession session = req.getSession(false);
        return describe(accounts.valid(session) ? session : null);
    }

    private SessionInfo describe(HttpSession session) {
        if (session == null) return new SessionInfo(false,"","","","",false,false,List.of());
        return new SessionInfo(true, (String)session.getAttribute("adminUser"),
                (String)session.getAttribute("csrf"), (String)session.getAttribute("adminRole"),
                (String)session.getAttribute("adminName"),
                Boolean.TRUE.equals(session.getAttribute("adminManaged")),
                Boolean.TRUE.equals(session.getAttribute("adminHasPassword")), permissions.menus(session));
    }

    @PostMapping(value = "/login", consumes = "application/json")
    SessionInfo login(@RequestBody Login body, HttpServletRequest req, HttpServletResponse res) {
        res.setHeader("Cache-Control","no-store");
        var account = accounts.passwordLogin(body.username(),body.password());
        if (account == null || !accounts.recordLogin(account)) {
            telemetry.log("admin.login.denied", "WARN", "", "运营登录未通过");
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码不正确，或账号已停用");
        }
        HttpSession previous = req.getSession(false);
        if (previous != null) previous.invalidate();
        HttpSession session = req.getSession(true);
        session.setAttribute("adminId", account.id());
        session.setAttribute("adminUser", account.username());
        session.setAttribute("adminRole", account.role());
        session.setAttribute("adminName", account.name());
        session.setAttribute("adminVersion", account.version());
        session.setAttribute("adminManaged", account.managed());
        session.setAttribute("adminHasPassword", account.hasPassword());
        session.setAttribute("csrf", UUID.randomUUID().toString());
        telemetry.log("admin.login","INFO",account.id(),"运营会话已建立");
        return describe(session);
    }

    @PostMapping(value = "/password", consumes = "application/json")
    Map<String,Boolean> changePassword(@RequestBody ChangePassword input, HttpSession session) {
        accounts.changeOwnPassword(session, input.currentPassword(), input.password());
        session.invalidate();
        return Map.of("ok",true);
    }

    @PostMapping("/logout")
    Map<String, Boolean> logout(HttpServletRequest req) {
        req.getSession(false).invalidate();
        telemetry.log("admin.logout", "INFO", "", "运营会话已结束");
        return Map.of("ok", true);
    }

    static boolean match(String expected, String supplied) {
        return expected != null && supplied != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }
}
