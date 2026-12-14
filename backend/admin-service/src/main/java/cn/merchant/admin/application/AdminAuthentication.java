package cn.merchant.admin.application;

import cn.merchant.admin.domain.AdminAccount;
import cn.merchant.admin.domain.Passwords;
import cn.merchant.admin.domain.gateway.AdminDirectory;
import cn.merchant.common.Telemetry;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class AdminAuthentication {
    private final AdminDirectory directory;
    private final Telemetry telemetry;

    public AdminAuthentication(AdminDirectory directory, Telemetry telemetry) {
        this.directory = directory;
        this.telemetry = telemetry;
    }

    public record Identity(AdminAccount account, List<String> menus) {}

    public Identity login(String username, String password) {
        var identity = authenticate(username, password);
        if (identity == null || !directory.recordLogin(identity.account(), Instant.now())) {
            telemetry.log("admin.login.denied", "WARN", "", "运营登录未通过");
            return null;
        }
        telemetry.log("admin.login", "INFO", identity.account().id(), "运营登录成功");
        return identity;
    }

    private Identity authenticate(String username, String password) {
        String login = username == null ? "" : username.trim();
        if (login.isEmpty() || login.length() > 128 || password == null || password.isEmpty()
                || password.length() > 128) return null;
        var credential = directory.loginCredential(login);
        if (credential == null || !credential.account().username().equalsIgnoreCase(login)
                || !Passwords.verify(password, credential.hash())) return null;
        return identity(credential.account());
    }

    // Check the stored revision and the current grants on every request, including session refresh.
    public Identity validate(String id, Long version, String username, String role) {
        if (id == null || version == null || username == null || role == null) return null;
        var account = directory.find(id);
        if (account == null || version != account.version() || !account.id().equals(id)
                || !account.username().equals(username) || !account.role().equals(role)) return null;
        return identity(account);
    }

    private Identity identity(AdminAccount account) {
        if (!account.canSignIn()) return null;
        List<String> menus = directory.menus(account.role());
        return menus.isEmpty() ? null : new Identity(account, menus);
    }

    public void logout() {
        telemetry.log("admin.logout", "INFO", "", "运营会话已结束");
    }
}
