package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import cn.merchant.admin.domain.gateway.StaffRoster;
import java.util.*;
import static cn.merchant.common.domain.BusinessException.invalid;

public final class Welcome {
    private Welcome() {}

    public record Template(String name, List<String> parts) {}
    public record TemplateChange(Template previous, Template updated) {}
    public record Rule(String industryCode, String staffId, boolean enabled, List<String> parts) {}
    public record Batch(String industryCode, Integer version, List<String> staffIds, Boolean enabled,
                 List<String> parts, Boolean reset) {}
    public record StaffRule(String staffId, boolean enabled, List<String> parts, long version) {}
    public record Target(String staffId, Long version) {}
    public record StaffBatch(List<Target> accounts, Boolean enabled, List<String> parts, Boolean reset) {}
    public record Binding(String industryCode, String staffId) {}
    public record Snapshot(boolean available, List<Template> templates, List<Rule> overrides,
                    List<StaffRule> staffDefaults, List<Binding> bindings,
                    List<Industry> industries, List<StaffRoster.Option> staff) {}

    public static String templateName(Template input) {
        String name = input == null ? "" : Objects.toString(input.name(), "").strip();
        if (name.isBlank() || name.length()>64 || name.chars().anyMatch(Character::isISOControl))
            throw invalid("模板名须为 1 至 64 个字符，不能包含控制字符");
        return name;
    }

    public static List<String> normalize(List<String> raw, boolean required) {
        if (raw == null) raw = List.of();
        if ((required && raw.isEmpty()) || raw.size()>10) throw invalid("请配置 1 至 10 段欢迎语");
        var parts = raw.stream().map(s -> Objects.toString(s,"").strip()).toList();
        if (parts.stream().anyMatch(String::isBlank)) throw invalid("欢迎语段落不能为空");
        if (String.join("\n",parts).length()>1000) throw invalid("合并后的欢迎语不能超过 1000 个字符");
        return parts;
    }

    public static Set<String> recipients(List<String> selected, Set<String> members) {
        Set<String> unique = new LinkedHashSet<>();
        for (String id : selected) {
            if (id == null || !members.contains(id) || !unique.add(id))
                throw invalid("客服不属于当前行业或重复选择");
        }
        return unique;
    }

    public static BusinessException stale() {
        return new BusinessException(409, "客服话术已更新，请返回列表刷新后重试");
    }
}
