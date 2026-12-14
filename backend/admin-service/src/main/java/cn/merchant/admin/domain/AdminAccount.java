package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import static cn.merchant.common.domain.BusinessException.invalid;

public record AdminAccount(String id, String username, String name, String phone, String role,
                           boolean enabled, Instant lastLoginAt, long version, boolean managed,
                           boolean hasPassword) {
    public static final String ROOT_ID = "system-admin";

    public static AdminAccount systemAdmin(String username) {
        return new AdminAccount(ROOT_ID, username, "超级管理员", "", AdminRole.SUPER, true, null, 1, true, true);
    }

    public static AdminAccount create(String username, String name, String phone, String role, Boolean enabled) {
        String login = clean(username).toLowerCase(Locale.ROOT);
        if (!login.matches("[a-z0-9][a-z0-9_.-]{1,63}")) {
            throw invalid("账号须为 2 到 64 位，使用字母或数字开头");
        }
        String displayName = clean(name);
        String mobile = clean(phone);
        validateProfile(displayName, mobile);
        return new AdminAccount(UUID.randomUUID().toString(), login, displayName, mobile,
                role == null ? AdminRole.OPERATOR : clean(role), enabled == null || enabled, null, 1, false, true);
    }

    public AdminAccount edit(String actor, String login, String displayName, String mobile,
                             String roleCode, Boolean active) {
        if (login != null && !username.equalsIgnoreCase(clean(login))) throw invalid("登录账号不可更改");
        String nextName = displayName == null ? name : clean(displayName);
        String nextPhone = mobile == null ? phone : clean(mobile);
        String nextRole = roleCode == null ? role : clean(roleCode);
        boolean nextEnabled = active == null ? enabled : active;
        validateProfile(nextName, nextPhone);
        if ((id.equals(actor) || managed) && (nextEnabled != enabled || !nextRole.equals(role))) {
            throw invalid("当前账号或系统托管账号不能执行此操作");
        }
        return new AdminAccount(id, username, nextName, nextPhone, nextRole, nextEnabled,
                lastLoginAt, version, managed, hasPassword);
    }

    public boolean isSystemAdmin() {
        return managed && ROOT_ID.equals(id) && AdminRole.SUPER.equals(role);
    }

    public boolean canSignIn() {
        return enabled && hasPassword && (isSystemAdmin() || (!managed && !ROOT_ID.equals(id)));
    }

    public void checkVersion(Long requested) {
        if (requested == null || requested != version) throw stale();
    }

    public void checkResetBy(String actor) {
        if (managed || ROOT_ID.equals(id)) throw invalid("系统管理员只能自行修改密码");
        if (id.equals(actor)) throw invalid("请通过修改密码验证当前密码");
    }

    private static void validateProfile(String name, String phone) {
        if (name.isBlank() || name.length() > 64) throw invalid("请填写 64 字以内的姓名");
        if (!phone.isEmpty() && !phone.matches("1[3-9][0-9]{9}")) throw invalid("请填写正确的手机号");
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    public static BusinessException stale() {
        return new BusinessException(409, "账号已更新，请刷新后重试");
    }
}
