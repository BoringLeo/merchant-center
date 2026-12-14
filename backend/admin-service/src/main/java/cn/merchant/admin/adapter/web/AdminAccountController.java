package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.AdminAccountService;
import cn.merchant.admin.application.AdminAccountService.Edit;
import cn.merchant.admin.domain.AdminAccount;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@SuperAdminOnly
@RequestMapping("/api/admin")
public class AdminAccountController {
    private final AdminAccountService accounts;

    public AdminAccountController(AdminAccountService accounts) {
        this.accounts = accounts;
    }

    public record ResetPassword(String password, Long version) {
        @Override public String toString() { return "ResetPassword[redacted]"; }
    }

    public record Role(String code, String name, List<String> menus) {}

    public record Account(String id, String username, String name, String phone, String role, boolean enabled,
                          Instant lastLoginAt, boolean current, long version, boolean managed, boolean hasPassword) {
        static Account view(AdminAccount account, String actor) {
            return new Account(account.id(), account.username(), account.name(), account.phone(), account.role(),
                    account.enabled(), account.lastLoginAt(), account.id().equals(actor), account.version(),
                    account.managed(), account.hasPassword());
        }
    }

    @GetMapping("/roles")
    public List<Role> roles() {
        return accounts.roles().stream().map(role -> new Role(role.code(), role.name(), role.menus())).toList();
    }

    @GetMapping("/accounts")
    public List<Account> list(HttpSession session) {
        String actor = AdminSessions.actor(session);
        return accounts.list().stream().map(account -> Account.view(account, actor)).toList();
    }

    @PostMapping("/accounts")
    public Account create(@RequestBody Edit input, HttpSession session) {
        String actor = AdminSessions.actor(session);
        return Account.view(accounts.create(input, actor), actor);
    }

    @PatchMapping("/accounts/{id}")
    public Account update(@PathVariable String id, @RequestBody Edit input, HttpSession session) {
        String actor = AdminSessions.actor(session);
        var updated = accounts.update(id, input, actor);
        if (updated.id().equals(actor)) AdminSessions.refresh(session, updated);
        return Account.view(updated, actor);
    }

    @PostMapping(value = "/accounts/{id}/password", consumes = "application/json")
    public Map<String, Boolean> resetPassword(@PathVariable String id, @RequestBody ResetPassword input,
                                              HttpSession session) {
        accounts.resetPassword(id, input.version(), input.password(), AdminSessions.actor(session));
        return Map.of("ok", true);
    }
}
