package cn.merchant.common;

import java.net.InetAddress;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration
public class RuntimeConfiguration {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> profileBoundary(Environment environment) {
        boolean local = environment.acceptsProfiles(Profiles.of("local"));
        boolean production = environment.acceptsProfiles(Profiles.of("production"));
        if (local == production || environment.acceptsProfiles(Profiles.of("test"))) {
            throw new IllegalStateException("Choose exactly one profile: production or local");
        }
        String url = environment.getProperty("spring.datasource.url", "");
        if (!url.startsWith("jdbc:mysql:")) {
            throw new IllegalStateException("MySQL is required");
        }
        return factory -> {
            if (!production) factory.setAddress(InetAddress.getLoopbackAddress());
        };
    }
}
