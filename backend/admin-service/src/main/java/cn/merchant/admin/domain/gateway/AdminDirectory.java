package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.AdminAccount;
import cn.merchant.admin.domain.AdminRole;
import java.time.Instant;
import java.util.List;

public interface AdminDirectory {
    record Credential(AdminAccount account, String hash) {
        @Override public String toString() { return "Credential[redacted]"; }
    }

    AdminAccount find(String id);
    List<AdminAccount> accounts();
    Credential credential(String id);
    Credential loginCredential(String username);
    boolean usernameTaken(String username, String exceptId);
    boolean add(AdminAccount account, String hash);
    boolean initializePassword(AdminAccount account, String username, String hash);
    boolean saveProfile(AdminAccount account);
    boolean replacePassword(AdminAccount account, String hash);
    boolean recordLogin(AdminAccount account, Instant at);
    List<AdminRole> roles();
    List<String> menus(String role);
}
