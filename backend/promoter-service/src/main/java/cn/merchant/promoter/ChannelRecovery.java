package cn.merchant.promoter;

import cn.merchant.common.Telemetry;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.WebApplicationContext;

/** Operator-only command. No public endpoint and no creation or modification of a remote channel. */
@Component
@ConditionalOnProperty(name="merchant.recover-channel")
class ChannelRecovery implements ApplicationRunner {
    private final Environment env;
    private final ApplicationContext context;
    private final JdbcTemplate db;
    private final WechatGateway wx;
    private final Telemetry telemetry;
    ChannelRecovery(Environment env, ApplicationContext context, JdbcTemplate db, WechatGateway wx, Telemetry telemetry) {
        this.env=env;this.context=context;this.db=db;this.wx=wx;this.telemetry=telemetry;
    }
    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext || !env.acceptsProfiles(Profiles.of("production & !local & !test")))
            throw new IllegalStateException("Channel recovery requires production profile and spring.main.web-application-type=none");
        String key=env.getRequiredProperty("merchant.recover-channel");
        String configId=env.getProperty("merchant.remote-config-id");
        if (!key.matches("[0-9a-f]{24}") || (configId!=null && (configId.isBlank() || configId.length()>128)))
            throw new IllegalArgumentException("Invalid channel or remote config identifier");
        recover(key,configId);
    }
    void recover(String key, String configId) {
        record Local(String staff,String state,String configId) {}
        var local=db.query("SELECT staff_id,provision_status,remote_config_id FROM mc_channel WHERE channel_key=?",
                (r,n)->new Local(r.getString(1),r.getString(2),r.getString(3)),key)
                .stream().findFirst().orElseThrow(()->new Problem(404,"没有该渠道签发记录。"));
        if (configId==null) configId=local.configId();
        if (configId==null || configId.isBlank())
            throw new Problem(409,"本地未记录企微配置编号，请核实后指定 merchant.remote-config-id。");
        if (local.configId()!=null && !configId.equals(local.configId()))
            throw new Problem(409,"该渠道已关联其他企微配置，已保留原状态。");
        if ("READY".equals(local.state())) {
            if (configId.equals(local.configId())) return;
            throw new Problem(409,"本地可用渠道缺少配置编号，请人工核对。");
        }
        var verified=wx.confirmedContact(key,local.staff(),configId);
        // When the original worker has already finished, never overwrite its result.
        int rows=db.update("""
                UPDATE mc_channel SET remote_config_id=COALESCE(remote_config_id,?),qr_url=NULL,provision_status='READY'
                WHERE channel_key=? AND provision_status IN ('CREATING','UNKNOWN','RETRY')
                AND (remote_config_id IS NULL OR remote_config_id=?)
                """,verified.configId(),key,local.configId());
        if (rows!=1) throw new Problem(409,"渠道状态已变化，请重新核对。");
        telemetry.log("claim.reconciled","INFO",key,"platform=wecom action=confirmed-existing-channel");
    }
}
