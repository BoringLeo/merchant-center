package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.Welcome;
import cn.merchant.admin.domain.Welcome.*;
import cn.merchant.admin.domain.gateway.WelcomeGateway;
import cn.merchant.admin.infrastructure.persistence.mapper.WelcomeMapper;
import cn.merchant.common.domain.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import static java.nio.charset.StandardCharsets.UTF_8;

@Repository
public class MyBatisWelcomeGateway implements WelcomeGateway {
    private final WelcomeMapper mapper;
    private final ObjectMapper json;

    public MyBatisWelcomeGateway(WelcomeMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    public boolean installed() { return mapper.tableCount() == 2; }

    public boolean staffInstalled() { return mapper.staffTableCount() == 1; }

    private Template template(WelcomeMapper.TemplateRow row) {
        return new Template(row.name(), decode(row.json()));
    }

    public List<Template> templates() { return mapper.templates().stream().map(this::template).toList(); }

    public Optional<Template> lockTemplate(String name) {
        return Optional.ofNullable(mapper.lockTemplate(name)).map(this::template);
    }

    public void addTemplate(Template template) {
        try {
            mapper.addTemplate(template.name(), encode(template.parts()));
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(409, "模板名已存在，请换一个名称");
        }
    }

    public void updateTemplate(String previous, Template template) {
        try {
            mapper.updateTemplate(previous, template.name(), encode(template.parts()));
        } catch (DuplicateKeyException duplicate) {
            throw new BusinessException(409, "模板名已存在，请换一个名称");
        }
    }

    public void deleteTemplate(String name) { mapper.deleteTemplate(name); }

    public List<Rule> overrides(boolean deletions) {
        return mapper.overrides(deletions).stream().map(row ->
                new Rule(row.code(), new String(row.staff(), UTF_8), row.enabled(), decode(row.json()))).toList();
    }

    public List<String> overriddenStaff(String code) {
        return mapper.overriddenStaff(code).stream().map(id -> new String(id, UTF_8)).toList();
    }

    public void removeOverride(String code, String id) { mapper.removeOverride(code, id.getBytes(UTF_8)); }

    public void addOverride(Rule rule) {
        mapper.addOverride(rule.industryCode(), rule.staffId().getBytes(UTF_8), rule.enabled(), encode(rule.parts()));
    }

    public List<Binding> bindings(boolean deletions) {
        return mapper.bindings(deletions).stream().map(row -> new Binding(row.code(), new String(row.staff(), UTF_8))).toList();
    }

    public List<StaffRule> staffDefaults() {
        return mapper.staffDefaults().stream().map(row ->
                new StaffRule(new String(row.staff(), UTF_8), row.enabled(), decode(row.json()), row.version())).toList();
    }

    public Long lockStaff(String id) { return mapper.lockStaff(id.getBytes(UTF_8)); }

    public void removeStaff(String id) { mapper.removeStaff(id.getBytes(UTF_8)); }

    public void addStaff(String id, boolean enabled, List<String> parts) {
        try {
            mapper.addStaff(id.getBytes(UTF_8), enabled, encode(parts));
        } catch (DuplicateKeyException conflict) {
            throw Welcome.stale();
        }
    }

    private String encode(List<String> parts) {
        try {
            return json.writeValueAsString(parts);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法保存欢迎语内容",ex);
        }
    }

    private List<String> decode(String value) {
        try {
            return List.of(json.readValue(value, String[].class));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("欢迎语配置格式有误",ex);
        }
    }
}
