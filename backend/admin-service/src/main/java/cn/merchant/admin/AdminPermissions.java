package cn.merchant.admin;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerMapping;

@Component
class AdminPermissions {
    private static final Set<String> BUSINESS = Set.of("promoters", "industries", "promotions",
            "welcome", "overview", "conversions");
    private static final Set<String> PRIVILEGED = Set.of("accounts", "monitor", "events");
    private final JdbcTemplate db;
    AdminPermissions(JdbcTemplate db) { this.db = db; }

    record Role(String code, String name, List<String> menus) {}

    private List<String> granted(String role) {
        boolean root = AdminAccounts.SUPER.equals(role);
        if (!root && !AdminAccounts.OPERATOR.equals(role)) return List.of();
        return db.queryForList("""
                SELECT m.menu_code FROM mc_admin_role_menu m
                  JOIN mc_admin_role r ON r.role_code=m.role_code
                WHERE r.role_code=? AND r.enabled=1 ORDER BY m.display_order, m.menu_code
                """, String.class, role).stream()
            .filter(key -> BUSINESS.contains(key) || (root && PRIVILEGED.contains(key))).toList();
    }

    boolean enabled(String role) { return !granted(role).isEmpty(); }

    List<String> menus(HttpSession session) {
        return session == null ? List.of() : granted((String)session.getAttribute("adminRole"));
    }

    List<Role> roles() {
        return db.query("SELECT role_code,role_name FROM mc_admin_role WHERE enabled=1 ORDER BY role_code DESC",
                (r,n) -> new Role(r.getString(1),r.getString(2),List.of())).stream()
            .map(role -> new Role(role.code(),role.name(),granted(role.code())))
            .filter(role -> !role.menus().isEmpty()).toList();
    }

    // Match Spring's selected endpoint, never a client-provided path or menu name.
    void check(HttpServletRequest request, HttpSession session, Object handler) {
        Object matched = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String path = matched == null ? "" : matched.toString();
        if (path.equals("/api/admin/logout") || path.equals("/api/admin/password")) return;
        List<String> keys = menus(session);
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

@RestController
@SuperAdminOnly
class AdminRoleController {
    private final AdminPermissions permissions;
    AdminRoleController(AdminPermissions permissions) { this.permissions = permissions; }

    @GetMapping("/api/admin/roles")
    List<AdminPermissions.Role> roles() { return permissions.roles(); }
}
