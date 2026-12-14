package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import java.time.Instant;
import java.util.Objects;

import static cn.merchant.common.domain.BusinessException.invalid;

public record PromoterAccount(String id, String name, boolean enabled, String phone, Instant lastLoginAt) {
    public record Change(String name, String phone, Boolean enabled,
                         String previousName, String previousPhone, Boolean previousEnabled) {
        public Change {
            if (phone == null || (!phone.isEmpty() && !phone.matches("1[3-9][0-9]{9}"))) {
                throw invalid("请输入正确的 11 位手机号");
            }
            if (phone.isEmpty()) phone = null;

            // Older clients submit only the current and previous phone numbers.
            boolean phoneOnly = name == null && previousName == null && enabled == null && previousEnabled == null;
            if (!phoneOnly) {
                name = Objects.toString(name, "").strip();
                if (name.isEmpty() || name.length() > 128 || name.chars().anyMatch(Character::isISOControl)) {
                    throw invalid("请填写 1 到 128 个字符的地推账号名");
                }
                if (enabled == null || previousEnabled == null || previousName == null) {
                    throw invalid("账号信息不完整，请刷新后重试");
                }
            }
        }
    }

    public PromoterAccount apply(Change change) {
        boolean phoneOnly = change.name() == null;
        if (!Objects.equals(phone, change.previousPhone()) ||
                (!phoneOnly && (!name.equals(change.previousName()) || enabled != change.previousEnabled()))) {
            throw new BusinessException(409, "地推人员账号已被修改，请刷新后重试");
        }
        return new PromoterAccount(id, phoneOnly ? name : change.name(), phoneOnly ? enabled : change.enabled(),
                change.phone(), lastLoginAt);
    }
}
