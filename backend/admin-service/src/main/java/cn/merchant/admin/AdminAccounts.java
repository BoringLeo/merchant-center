package cn.merchant.admin;

import cn.merchant.common.Telemetry;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@SuperAdminOnly
@DependsOnDatabaseInitialization
@RequestMapping("/api/admin/accounts")
class AdminAccounts {
    static final String SUPER = "SUPER_ADMIN", OPERATOR = "OPERATOR";
    static final String ROOT_ID = "system-admin";
    private final JdbcTemplate db;
    private final Telemetry telemetry;
    private final Environment env;
    private final AdminPermissions permissions;

    AdminAccounts(JdbcTemplate db, Telemetry telemetry, Environment env, AdminPermissions permissions) {
        this.db = db;
        this.telemetry = telemetry;
        this.env = env;
        this.permissions = permissions;
    }

    record Edit(String username, String name, String phone, String role, Boolean enabled,
                String password, Long version) {
        @Override public String toString() { return "Edit[redacted]"; }
    }
    record ResetPassword(String password, Long version) {
        @Override public String toString() { return "ResetPassword[redacted]"; }
    }
    record Account(String id, String username, String name, String phone, String role, boolean enabled,
                   Instant lastLoginAt, boolean current, long version,
                   boolean managed, boolean hasPassword) {}
    private record Entry(Account account, String hash) {
        @Override public String toString() { return "Entry[redacted]"; }
    }
    private static String clean(String s) { return s == null ? "" : s.trim(); }
    private static String nullable(String s) { return s.isEmpty() ? null : s; }

    private static Account read(ResultSet rs, String current) throws SQLException {
        var last = rs.getTimestamp("last_login_at");
        return new Account(rs.getString("id"), rs.getString("username"), rs.getString("display_name"),
                clean(rs.getString("phone")), rs.getString("role_code"), rs.getBoolean("enabled"),
                last == null ? null : last.toInstant(), rs.getString("id").equals(current),
                rs.getLong("version"), rs.getBoolean("managed"),
                rs.getString("password_hash") != null);
    }

    private Entry lookup(String column, String value) {
        if (value == null || value.isBlank()) return null;
        String condition = "username".equals(column) ? "LOWER(username)=LOWER(?)" : "id=?";
        var rows = db.query("SELECT * FROM mc_admin_account WHERE " + condition,
                (r,n) -> new Entry(read(r, null), r.getString("password_hash")), value);
        return rows.size() == 1 ? rows.get(0) : null;
    }

    private Account byId(String id) {
        Entry row = lookup("id", id);
        return row == null ? null : row.account();
    }

    @PostConstruct
    void initialize() {
        Account current = byId(ROOT_ID);
        if (current != null) {
            if (!current.managed() || !SUPER.equals(current.role()))
                throw new IllegalStateException("系统管理员标识与原有账号冲突，请核对账号信息");
            // A stored credential is authoritative, including after a password change or restart.
            if (current.hasPassword()) return;
        }
        String username = clean(env.getProperty("ADMIN_USERNAME"));
        String password = env.getProperty("ADMIN_PASSWORD");
        if (username.isEmpty() || username.length() > 128 || !Passwords.allowed(password))
            throw new IllegalStateException("首次部署须配置有效的 ADMIN_USERNAME 和符合强度要求的 ADMIN_PASSWORD");
        if (db.queryForObject("SELECT COUNT(*) FROM mc_admin_account WHERE LOWER(username)=LOWER(?) AND id<>?",
                Integer.class, username, ROOT_ID) != 0)
            throw new IllegalStateException("系统登录名与已有账号冲突，请先核对原账号，未覆盖任何用户");
        try {
            if (current == null) {
                db.update("""
                    INSERT INTO mc_admin_account (id,username,display_name,role_code,managed,password_hash)
                    VALUES (?,?,?,?,1,?)
                    """, ROOT_ID, username, "超级管理员", SUPER, Passwords.hash(password));
            } else {
                db.update("""
                    UPDATE mc_admin_account SET username=?,password_hash=?,
                    version=version+1,updated_at=CURRENT_TIMESTAMP(3)
                    WHERE id=? AND managed=1 AND password_hash IS NULL
                    """, username, Passwords.hash(password), ROOT_ID);
            }
        } catch (DuplicateKeyException concurrent) {
            Account stored = byId(ROOT_ID);
            if (stored == null || !stored.managed() || !SUPER.equals(stored.role()) || !stored.hasPassword())
                throw new IllegalStateException("系统管理员账号初始化冲突，请核对登录名");
        }
    }

    Account passwordLogin(String username, String password) {
        String login = clean(username);
        if (login.isEmpty() || login.length() > 128 || password == null || password.isEmpty()
                || password.length() > 128 || Passwords.blocked(password)) return null;
        Entry entry = lookup("username",login);
        if (entry == null || !entry.account().username().equalsIgnoreCase(login)
                || !active(entry.account()) || !Passwords.verify(password,entry.hash())) return null;
        return entry.account();
    }

    private boolean active(Account account) {
        if (account.managed() || ROOT_ID.equals(account.id())) {
            if (!account.managed() || !ROOT_ID.equals(account.id()) || !SUPER.equals(account.role())) return false;
        }
        return account.enabled() && account.hasPassword() && permissions.enabled(account.role());
    }

    boolean valid(HttpSession session) {
        if (session == null || session.getAttribute("adminUser") == null) return false;
        Account a = byId((String)session.getAttribute("adminId"));
        boolean ok = a != null && Long.valueOf(a.version()).equals(session.getAttribute("adminVersion"))
                && a.username().equals(session.getAttribute("adminUser"))
                && a.role().equals(session.getAttribute("adminRole")) && active(a);
        if (!ok) session.invalidate();
        return ok;
    }

    boolean recordLogin(Account a) {
        return db.update("""
                UPDATE mc_admin_account SET last_login_at=? WHERE id=? AND version=? AND enabled=1
                """, Timestamp.from(Instant.now()), a.id(), a.version()) == 1;
    }

    @GetMapping
    List<Account> list(HttpSession session) {
        String current = (String)session.getAttribute("adminId");
        return db.query("SELECT * FROM mc_admin_account ORDER BY managed DESC, created_at DESC, id",
                (r,n) -> read(r,current));
    }

    @PostMapping
    @Transactional
    Account create(@RequestBody Edit input, HttpSession session) {
        return save(input, null, session);
    }

    @PatchMapping("/{id}")
    @Transactional
    Account update(@PathVariable String id, @RequestBody Edit input, HttpSession session) {
        Account old = byId(id);
        if (old == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "管理员不存在");
        if (input.version() == null || input.version() != old.version()) throw stale();
        return save(input, old, session);
    }

    private static String passwordForWrite(String password) {
        if (!Passwords.allowed(password))
            throw invalid("请设置 8 到 128 位密码，仅限大小写字母、数字及 !@#$%^&*()_+-=.?，至少包含三类并避开常见弱密码");
        return password;
    }

    private static void checkEditable(Account account) {
        if (account.managed() || ROOT_ID.equals(account.id()))
            throw invalid("系统管理员只能自行修改密码");
    }

    @PostMapping(value = "/{id}/password", consumes = "application/json")
    @Transactional
    Map<String,Boolean> resetPassword(@PathVariable String id, @RequestBody ResetPassword input, HttpSession session) {
        Account target = byId(id);
        if (target == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "管理员不存在");
        checkEditable(target);
        String actor = (String)session.getAttribute("adminId");
        if (target.id().equals(actor)) throw invalid("请通过修改密码验证当前密码");
        if (input.version() == null || input.version() != target.version()) throw stale();
        replacePassword(target, passwordForWrite(input.password()), actor, "admin.password.reset");
        return Map.of("ok",true);
    }

    // The actor comes only from the authenticated session. No target identifier is accepted.
    @Transactional
    void changeOwnPassword(HttpSession session, String currentPassword, String password) {
        String actor = (String)session.getAttribute("adminId");
        Entry entry = lookup("id", actor);
        if (entry == null || !entry.account().enabled()
                || !Long.valueOf(entry.account().version()).equals(session.getAttribute("adminVersion"))) throw stale();
        Account target = entry.account();
        if (!target.hasPassword()) throw invalid("该账号尚未设置密码，请联系超级管理员");
        if (currentPassword == null || currentPassword.isEmpty() || currentPassword.length() > 128
                || !Passwords.verify(currentPassword, entry.hash())) throw invalid("当前密码不正确");
        replacePassword(target, passwordForWrite(password), actor, "admin.password.change");
    }

    private void replacePassword(Account target, String password, String actor, String event) {
        // The version check prevents overwriting concurrent password or role changes.
        int changed = db.update("""
                UPDATE mc_admin_account SET password_hash=?,version=version+1,updated_at=CURRENT_TIMESTAMP(3)
                WHERE id=? AND version=?
                """, Passwords.hash(password), target.id(), target.version());
        if (changed != 1) throw stale();
        telemetry.log(event, "INFO", target.id(), "操作人=" + actor);
    }

    private Account save(Edit input, Account old, HttpSession session) {
        boolean create = old == null;
        String current = (String)session.getAttribute("adminId");
        String id = create ? UUID.randomUUID().toString() : old.id();
        String login = create ? clean(input.username()).toLowerCase(Locale.ROOT) : old.username();
        String name = create || input.name()!=null ? clean(input.name()) : old.name();
        String phone = create || input.phone()!=null ? clean(input.phone()) : old.phone();
        String role = input.role() != null ? clean(input.role()) : create ? OPERATOR : old.role();
        boolean enabled = input.enabled() != null ? input.enabled() : create || old.enabled();
        if (create && !login.matches("[a-z0-9][a-z0-9_.-]{1,63}"))
            throw invalid("账号须为 2 到 64 位，使用字母或数字开头");
        if (!create && input.username()!=null && !old.username().equalsIgnoreCase(clean(input.username())))
            throw invalid("登录账号不可更改");
        if (name.isBlank() || name.length()>64) throw invalid("请填写 64 字以内的姓名");
        if (!phone.isEmpty() && !phone.matches("1[3-9][0-9]{9}")) throw invalid("请填写正确的手机号");
        if ((create || !old.role().equals(role) || enabled && !old.enabled()) && !permissions.enabled(role))
            throw invalid("请选择已启用且已分配菜单的管理员角色");
        if (!create && input.password()!=null) throw invalid("请通过专用的密码操作修改登录密码");
        if (!create && (id.equals(current) || old.managed()) &&
                (enabled != old.enabled() || !role.equals(old.role())))
            throw invalid("当前账号或系统托管账号不能执行此操作");
        String hash = create ? Passwords.hash(passwordForWrite(input.password())) : null;
        if (create && lookup("username",login) != null)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"登录账号已存在");
        try {
            if (create) {
                db.update("""
                    INSERT INTO mc_admin_account
                       (id,username,display_name,phone,role_code,enabled,password_hash)
                    VALUES (?,?,?,?,?,?,?)
                    """, id, login, name, nullable(phone), role, enabled?1:0, hash);
            } else {
                int changed = db.update("""
                    UPDATE mc_admin_account SET display_name=?,phone=?,role_code=?,enabled=?,
                    version=version+1,updated_at=CURRENT_TIMESTAMP(3)
                    WHERE id=? AND version=?
                    """,name,nullable(phone),role,enabled?1:0,id,old.version());
                if (changed != 1) throw stale();
            }
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"登录账号已存在");
        }
        telemetry.log(create ? "admin.account.create" : "admin.account.update","INFO",id,
                "操作人="+current+"，角色="+role+"，启用="+enabled);
        Account result = db.queryForObject("SELECT * FROM mc_admin_account WHERE id=?", (r,n)->read(r,current), id);
        if (id.equals(current)) {
            session.setAttribute("adminName", name);
            session.setAttribute("adminVersion", result.version());
        }
        return result;
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT,"账号已更新，请刷新后重试");
    }
}

final class Passwords {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int ITERATIONS = 600_000;
    // SHA-256 fingerprint for the weak-password denylist only. Credentials use salted PBKDF2.
    private static final byte[] BLOCKED_SHA256 = HexFormat.of().parseHex(
            "18bd4ebd1a9436142d16224c33327a9b8323ac8949af256d1c37930c6308b2db");

    static boolean blocked(String password) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8));
            return MessageDigest.isEqual(BLOCKED_SHA256, digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("密码校验算法不可用",e);
        }
    }

    static boolean allowed(String password) {
        if (password == null || password.length() < 8 || password.length() > 128) return false;
        int classes = 0;
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            if (c >= 'A' && c <= 'Z') classes |= 1;
            else if (c >= 'a' && c <= 'z') classes |= 2;
            else if (c >= '0' && c <= '9') classes |= 4;
            else if ("!@#$%^&*()_+-=.?".indexOf(c) >= 0) classes |= 8;
            else return false;
        }
        return Integer.bitCount(classes) >= 3 && !blocked(password);
    }

    private static byte[] derive(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("密码摘要算法不可用", ex);
        } finally {
            spec.clearPassword();
        }
    }
    static String hash(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var enc = Base64.getEncoder();
        return "pbkdf2-sha256$" + ITERATIONS + "$" + enc.encodeToString(salt) + "$" + enc.encodeToString(derive(password,salt));
    }
    static boolean verify(String password, String hash) {
        if (hash == null || !hash.startsWith("pbkdf2-sha256$"+ITERATIONS+"$")) return false;
        String[] parts = hash.split("\\$");
        if (parts.length != 4) return false;
        try {
            var dec = Base64.getDecoder();
            return MessageDigest.isEqual(derive(password,dec.decode(parts[2])),dec.decode(parts[3]));
        } catch (IllegalArgumentException badHash) {
            return false;
        }
    }
}
