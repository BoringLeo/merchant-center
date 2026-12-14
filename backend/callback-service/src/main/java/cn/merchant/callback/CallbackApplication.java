package cn.merchant.callback;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = "cn.merchant")
@EnableScheduling
public class CallbackApplication {
    public static void main(String[] args) {
        SpringApplication.run(CallbackApplication.class, args);
    }

    @Bean("callbackSchema")
    @Profile({"production","local"})
    InitializingBean verifySchema(JdbcTemplate db) {
        return () -> {
            db.queryForList("SELECT target_key FROM mc_group_join_way WHERE 1=0");
            db.queryForList("SELECT event_key FROM mc_cb_event WHERE 1=0");
            db.queryForList("SELECT welcome_key FROM mc_cb_welcome WHERE 1=0");
            db.queryForList("SELECT frozen_at FROM mc_baseline WHERE 1=0");
            db.queryForList("SELECT scope_key FROM mc_baseline_scope WHERE 1=0");
            db.queryForList("SELECT merchant_key FROM mc_baseline_friend WHERE 1=0");
            db.queryForList("SELECT merchant_key FROM mc_baseline_member WHERE 1=0");
        };
    }
}
