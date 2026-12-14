package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.AdminAccount;
import cn.merchant.admin.domain.AdminRole;
import cn.merchant.admin.domain.gateway.AdminDirectory;
import cn.merchant.admin.infrastructure.persistence.mapper.AdminDirectoryMapper;
import cn.merchant.admin.infrastructure.persistence.mapper.AdminDirectoryMapper.Grant;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisAdminDirectory implements AdminDirectory {
    private final AdminDirectoryMapper mapper;

    public MyBatisAdminDirectory(AdminDirectoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public AdminAccount find(String id) {
        var row = mapper.find(id);
        return row == null ? null : row.account();
    }

    @Override
    public List<AdminAccount> accounts() {
        return mapper.accounts().stream().map(AdminAccountRow::account).toList();
    }

    @Override
    public Credential credential(String id) {
        var row = mapper.credential(id);
        return row == null ? null : new Credential(row.account(), row.passwordHash());
    }

    @Override
    public Credential loginCredential(String username) {
        var rows = mapper.loginCredentials(username);
        if (rows.size() != 1) return null;
        var row = rows.getFirst();
        return new Credential(row.account(), row.passwordHash());
    }

    @Override
    public boolean usernameTaken(String username, String exceptId) {
        return mapper.usernameCount(username, exceptId) > 0;
    }

    @Override
    public boolean add(AdminAccount account, String hash) {
        try {
            return mapper.insert(AdminAccountRow.from(account, hash)) == 1;
        } catch (DuplicateKeyException conflict) {
            return false;
        }
    }

    @Override
    public boolean initializePassword(AdminAccount account, String username, String hash) {
        try {
            return mapper.initializePassword(account.id(), account.version(), username, hash) == 1;
        } catch (DuplicateKeyException conflict) {
            return false;
        }
    }

    @Override
    public boolean saveProfile(AdminAccount account) {
        return mapper.saveProfile(AdminAccountRow.from(account, null)) == 1;
    }

    @Override
    public boolean replacePassword(AdminAccount account, String hash) {
        return mapper.replacePassword(account.id(), account.version(), hash) == 1;
    }

    @Override
    public boolean recordLogin(AdminAccount account, Instant at) {
        return mapper.recordLogin(account.id(), account.version(), at) == 1;
    }

    @Override
    public List<AdminRole> roles() {
        var grants = mapper.grants(null).stream().collect(
                Collectors.groupingBy(Grant::code, LinkedHashMap::new, Collectors.toList()));
        return grants.values().stream().map(MyBatisAdminDirectory::role).toList();
    }

    @Override
    public List<String> menus(String code) {
        if (code == null) return List.of();
        List<Grant> grants = mapper.grants(code);
        return grants.isEmpty() || !code.equals(grants.getFirst().code()) ? List.of() : role(grants).menus();
    }

    private static AdminRole role(List<Grant> grants) {
        var first = grants.getFirst();
        return new AdminRole(first.code(), first.name(), grants.stream().map(Grant::menu).toList());
    }
}
