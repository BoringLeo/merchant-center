package cn.merchant.promoter.adapter.cli;

import cn.merchant.promoter.application.ProvisioningService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;
import org.springframework.web.context.WebApplicationContext;

/** Operator-only command. No public endpoint and no modification of a remote channel. */
@Component
@ConditionalOnProperty(name="merchant.recover-channel")
public class ChannelRecovery implements ApplicationRunner {
    private final Environment env;
    private final ApplicationContext context;
    private final ProvisioningService provisioning;

    public ChannelRecovery(Environment env, ApplicationContext context, ProvisioningService provisioning) {
        this.env = env;
        this.context = context;
        this.provisioning = provisioning;
    }

    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext || !env.acceptsProfiles(Profiles.of("production & !local & !test")))
            throw new IllegalStateException("Channel recovery requires production profile and spring.main.web-application-type=none");
        String key = env.getRequiredProperty("merchant.recover-channel");
        String configId = env.getProperty("merchant.remote-config-id");
        if (!key.matches("[0-9a-f]{24}") || (configId != null && (configId.isBlank() || configId.length() > 128)))
            throw new IllegalArgumentException("Invalid channel or remote config identifier");
        provisioning.recover(key, configId);
    }
}
