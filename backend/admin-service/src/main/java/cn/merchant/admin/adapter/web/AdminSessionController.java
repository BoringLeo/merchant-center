package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.AdminAccountService;
import cn.merchant.admin.application.AdminAuthentication;
import cn.merchant.admin.application.AdminAuthentication.Identity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminSessionController {
    private final AdminSessions sessions;
    private final AdminAuthentication authentication;
    private final AdminAccountService accounts;

    public AdminSessionController(AdminSessions sessions, AdminAuthentication authentication, AdminAccountService accounts) {
        this.sessions = sessions;
        this.authentication = authentication;
        this.accounts = accounts;
    }

    public record Login(String username, String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record ChangePassword(String currentPassword, String password) {
        @Override public String toString() { return "ChangePassword[redacted]"; }
    }
    public record SessionInfo(boolean authenticated, String username, String csrfToken,
                              String role, String name, boolean managed, boolean hasPassword, List<String> menus) {}

    @GetMapping("/session")
    public SessionInfo info(HttpServletRequest req, HttpServletResponse res) {
        res.setHeader("Cache-Control", "no-store");
        var session = req.getSession(false);
        return describe(sessions.current(session), session);
    }

    private static SessionInfo describe(Identity identity, HttpSession session) {
        if (identity == null) return new SessionInfo(false, "", "", "", "", false, false, List.of());
        var account = identity.account();
        return new SessionInfo(true, account.username(), AdminSessions.csrf(session), account.role(),
                account.name(), account.managed(), account.hasPassword(), identity.menus());
    }

    @PostMapping(value = "/login", consumes = "application/json")
    public SessionInfo login(@RequestBody Login body, HttpServletRequest req, HttpServletResponse res) {
        res.setHeader("Cache-Control", "no-store");
        var identity = authentication.login(body.username(), body.password());
        if (identity == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码不正确，或账号已停用");
        }
        return describe(identity, AdminSessions.start(req, identity.account()));
    }

    @PostMapping(value = "/password", consumes = "application/json")
    public Map<String, Boolean> changePassword(@RequestBody ChangePassword input, HttpSession session) {
        accounts.changeOwnPassword(AdminSessions.actor(session), AdminSessions.version(session),
                input.currentPassword(), input.password());
        session.invalidate();
        return Map.of("ok", true);
    }

    @PostMapping("/logout")
    public Map<String, Boolean> logout(HttpServletRequest req) {
        req.getSession(false).invalidate();
        authentication.logout();
        return Map.of("ok", true);
    }
}
