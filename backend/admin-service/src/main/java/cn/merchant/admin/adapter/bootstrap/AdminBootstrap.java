package cn.merchant.admin.adapter.bootstrap;

import cn.merchant.admin.application.AdminAccountService;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@DependsOnDatabaseInitialization
public class AdminBootstrap {
    public AdminBootstrap(AdminAccountService accounts, Environment environment) {
        accounts.initialize(environment.getProperty("ADMIN_USERNAME"), environment.getProperty("ADMIN_PASSWORD"));
    }
}
