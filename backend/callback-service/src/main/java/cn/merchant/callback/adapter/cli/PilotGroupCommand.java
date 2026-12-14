package cn.merchant.callback.adapter.cli;

import cn.merchant.callback.application.PilotGroupService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.context.WebApplicationContext;

@Component
@Profile("production")
@ConditionalOnProperty(name="merchant.prepare-group-qr", havingValue="true")
class PilotGroupCommand implements ApplicationRunner {
    private final Environment env;
    private final ConfigurableApplicationContext context;
    private final PilotGroupService service;

    PilotGroupCommand(Environment env, ConfigurableApplicationContext context, PilotGroupService service) {
        this.env = env;
        this.context = context;
        this.service = service;
    }

    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext ||
                !"none".equalsIgnoreCase(env.getProperty("spring.main.web-application-type")) ||
                env.getProperty("merchant.baseline.run", Boolean.class, false)) {
            throw new IllegalStateException("请单独运行非 Web 群码命令。");
        }
        required("WECOM_APP_SECRET");
        boolean changed = service.prepare(required("WECOM_PILOT_DATABASE"), required("WECOM_CORP_ID"),
                required("WECOM_PILOT_INDUSTRY"), required("WECOM_PILOT_STAFF"), required("WECOM_PILOT_GROUP"));
        System.out.println(changed ? "已绑定企微群码素材，请重新签发客服码。" : "已核对既有群码和群归属，未修改行业。");
        context.close();
    }

    private String required(String key) {
        String value = env.getRequiredProperty(key);
        if (value.isBlank() || !value.equals(value.strip())) throw new IllegalArgumentException("请核对 " + key);
        return value;
    }
}
