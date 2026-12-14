package cn.merchant.admin.application;

import cn.merchant.admin.domain.AdminAccount;
import cn.merchant.admin.domain.AdminRole;
import cn.merchant.admin.domain.Passwords;
import cn.merchant.admin.domain.gateway.AdminDirectory;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static cn.merchant.admin.domain.AdminAccount.ROOT_ID;
import static cn.merchant.admin.domain.AdminAccount.stale;
import static cn.merchant.common.domain.BusinessException.invalid;

@Service
public class AdminAccountService {
    private final AdminDirectory directory;
    private final Telemetry telemetry;

    public AdminAccountService(AdminDirectory directory, Telemetry telemetry) {
        this.directory = directory;
        this.telemetry = telemetry;
    }

    public record Edit(String username, String name, String phone, String role, Boolean enabled,
                       String password, Long version) {
        @Override public String toString() { return "Edit[redacted]"; }
    }

    // A stored credential is authoritative after the first successful deployment.
    public void initialize(String configuredName, String password) {
        var current = directory.find(ROOT_ID);
        if (current != null) {
            if (!current.isSystemAdmin()) {
                throw new IllegalStateException("系统管理员标识与原有账号冲突，请核对账号信息");
            }
            if (current.hasPassword()) return;
        }
        String username = configuredName == null ? "" : configuredName.trim();
        if (username.isEmpty() || username.length() > 128 || !Passwords.allowed(password)) {
            throw new IllegalStateException("首次部署须配置有效的 ADMIN_USERNAME 和符合强度要求的 ADMIN_PASSWORD");
        }
        if (directory.usernameTaken(username, ROOT_ID)) {
            throw new IllegalStateException("系统登录名与已有账号冲突，请先核对原账号，未覆盖任何用户");
        }
        String hash = Passwords.hash(password);
        boolean saved = current == null
                ? directory.add(AdminAccount.systemAdmin(username), hash)
                : directory.initializePassword(current, username, hash);
        if (!saved) {
            var stored = directory.find(ROOT_ID);
            if (stored == null || !stored.isSystemAdmin() || !stored.hasPassword()) {
                throw new IllegalStateException("系统管理员账号初始化冲突，请核对登录名");
            }
        }
    }

    public List<AdminRole> roles() {
        return directory.roles().stream().filter(AdminRole::assignable).toList();
    }

    public List<AdminAccount> list() {
        return directory.accounts();
    }

    @Transactional
    public AdminAccount create(Edit input, String actor) {
        var account = AdminAccount.create(input.username(), input.name(), input.phone(), input.role(), input.enabled());
        checkRole(account.role());
        String hash = Passwords.hash(input.password());
        if (directory.usernameTaken(account.username(), null) || !directory.add(account, hash)) {
            throw new BusinessException(409, "登录账号已存在");
        }
        return afterSave("admin.account.create", account, actor);
    }

    @Transactional
    public AdminAccount update(String id, Edit input, String actor) {
        var old = require(id);
        old.checkVersion(input.version());
        if (input.password() != null) throw invalid("请通过专用的密码操作修改登录密码");
        var changed = old.edit(actor, input.username(), input.name(), input.phone(), input.role(), input.enabled());
        if (!changed.role().equals(old.role()) || changed.enabled() && !old.enabled()) checkRole(changed.role());
        if (!directory.saveProfile(changed)) throw stale();
        return afterSave("admin.account.update", changed, actor);
    }

    @Transactional
    public void resetPassword(String id, Long version, String password, String actor) {
        var account = require(id);
        account.checkResetBy(actor);
        account.checkVersion(version);
        replacePassword(account, password, actor, "admin.password.reset");
    }

    @Transactional
    public void changeOwnPassword(String actor, Long version, String currentPassword, String password) {
        var entry = directory.credential(actor);
        if (entry == null || !entry.account().enabled()) throw stale();
        var account = entry.account();
        account.checkVersion(version);
        if (!account.hasPassword()) throw invalid("该账号尚未设置密码，请联系超级管理员");
        if (!Passwords.verify(currentPassword, entry.hash())) throw invalid("当前密码不正确");
        replacePassword(account, password, actor, "admin.password.change");
    }

    private void replacePassword(AdminAccount account, String password, String actor, String event) {
        if (!directory.replacePassword(account, Passwords.hash(password))) throw stale();
        telemetry.log(event, "INFO", account.id(), "操作人=" + actor);
    }

    private void checkRole(String code) {
        if (directory.menus(code).isEmpty()) throw invalid("请选择已启用且已分配菜单的管理员角色");
    }

    private AdminAccount require(String id) {
        var account = directory.find(id);
        if (account == null) throw new BusinessException(404, "管理员不存在");
        return account;
    }

    private AdminAccount afterSave(String event, AdminAccount account, String actor) {
        telemetry.log(event, "INFO", account.id(),
                "操作人=" + actor + "，角色=" + account.role() + "，启用=" + account.enabled());
        return require(account.id());
    }
}
