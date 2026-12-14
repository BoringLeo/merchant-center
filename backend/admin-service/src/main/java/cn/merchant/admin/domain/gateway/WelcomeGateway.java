package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.Welcome.*;
import java.util.List;
import java.util.Optional;

public interface WelcomeGateway {
    boolean installed();
    boolean staffInstalled();
    List<Template> templates();
    Optional<Template> lockTemplate(String name);
    void addTemplate(Template template);
    void updateTemplate(String previous, Template template);
    void deleteTemplate(String name);
    List<Rule> overrides(boolean deletions);
    List<String> overriddenStaff(String code);
    void removeOverride(String code, String id);
    void addOverride(Rule rule);
    List<Binding> bindings(boolean deletions);
    List<StaffRule> staffDefaults();
    Long lockStaff(String id);
    void removeStaff(String id);
    void addStaff(String id, boolean enabled, List<String> parts);
}
