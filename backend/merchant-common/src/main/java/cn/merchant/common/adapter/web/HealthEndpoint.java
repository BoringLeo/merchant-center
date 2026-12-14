package cn.merchant.common.adapter.web;

import java.util.Map;
import cn.merchant.common.application.SchemaProbe;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthEndpoint {
    private final SchemaProbe schema;
    private final String service;

    public HealthEndpoint(SchemaProbe schema, @Value("${spring.application.name}") String service) {
        this.schema = schema;
        this.service = service;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        schema.industryCount();
        return Map.of("status", "UP", "service", service);
    }
}
