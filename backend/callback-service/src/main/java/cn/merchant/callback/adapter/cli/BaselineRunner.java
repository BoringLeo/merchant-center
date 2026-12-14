package cn.merchant.callback.adapter.cli;

import cn.merchant.callback.application.Baseline;
import org.slf4j.LoggerFactory;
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
@ConditionalOnProperty(name="merchant.baseline.run", havingValue="true")
class BaselineRunner implements ApplicationRunner {
    private final Baseline baseline;
    private final Environment env;
    private final ConfigurableApplicationContext context;

    BaselineRunner(Baseline baseline, Environment env, ConfigurableApplicationContext context) {
        this.baseline = baseline;
        this.env = env;
        this.context = context;
    }

    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext ||
                !"none".equalsIgnoreCase(env.getProperty("spring.main.web-application-type", ""))) {
            throw new IllegalStateException("Run the baseline collector as a standalone non-web process");
        }
        if (env.getProperty("merchant.prepare-group-qr", Boolean.class, false))
            throw new IllegalStateException("Run the baseline capture and group provisioning separately");
        var result = baseline.freeze();
        LoggerFactory.getLogger(BaselineRunner.class).info("baseline created={} frozenAt={}", result.created(), result.frozenAt());
        context.close();
    }
}
