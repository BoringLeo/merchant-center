package cn.merchant.common;

import java.net.InetAddress;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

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
@RestController
class HealthEndpoint {
    private final JdbcTemplate db;
    private final String name;
    HealthEndpoint(JdbcTemplate db,@Value("${spring.application.name}") String name) { this.db=db; this.name=name; }
    @GetMapping("/health")
    Map<String,Object> health() {
        db.queryForObject("SELECT COUNT(*) FROM mc_industry", Integer.class);
        return Map.of("status","UP","service",name);
    }
}
