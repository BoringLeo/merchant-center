package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.AdminAccount;
import java.time.Instant;

public record AdminAccountRow(String id, String username, String displayName, String phone, String roleCode,
                              boolean enabled, Instant lastLoginAt, long version, boolean managed,
                              boolean hasPassword, String passwordHash) {
    static AdminAccountRow from(AdminAccount account, String hash) {
        return new AdminAccountRow(account.id(), account.username(), account.name(),
                account.phone().isEmpty() ? null : account.phone(), account.role(), account.enabled(),
                account.lastLoginAt(), account.version(), account.managed(), account.hasPassword(), hash);
    }

    AdminAccount account() {
        return new AdminAccount(id, username, displayName, phone == null ? "" : phone.trim(),
                roleCode, enabled, lastLoginAt, version, managed, hasPassword);
    }

    @Override public String toString() { return "AdminAccountRow[redacted]"; }
}
