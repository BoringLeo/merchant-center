package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.AdminAuthentication;
import cn.merchant.admin.application.AdminAuthentication.Identity;
import cn.merchant.admin.domain.AdminAccount;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AdminSessions {
    private final AdminAuthentication authentication;

    public AdminSessions(AdminAuthentication authentication) {
        this.authentication = authentication;
    }

    Identity current(HttpSession session) {
        if (session == null || session.getAttribute("adminUser") == null) return null;
        var identity = authentication.validate(actor(session), version(session),
                (String) session.getAttribute("adminUser"), (String) session.getAttribute("adminRole"));
        if (identity == null) session.invalidate();
        return identity;
    }

    static HttpSession start(HttpServletRequest request, AdminAccount account) {
        HttpSession previous = request.getSession(false);
        if (previous != null) previous.invalidate();
        HttpSession session = request.getSession(true);
        session.setAttribute("adminId", account.id());
        session.setAttribute("adminUser", account.username());
        session.setAttribute("adminRole", account.role());
        session.setAttribute("adminManaged", account.managed());
        session.setAttribute("adminHasPassword", account.hasPassword());
        session.setAttribute("csrf", UUID.randomUUID().toString());
        refresh(session, account);
        return session;
    }

    static void refresh(HttpSession session, AdminAccount account) {
        session.setAttribute("adminName", account.name());
        session.setAttribute("adminVersion", account.version());
    }

    static String actor(HttpSession session) {
        return (String) session.getAttribute("adminId");
    }

    static Long version(HttpSession session) {
        return (Long) session.getAttribute("adminVersion");
    }

    static String csrf(HttpSession session) {
        return (String) session.getAttribute("csrf");
    }
}
