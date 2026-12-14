package cn.merchant.admin.infrastructure.persistence.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WelcomeMapper {
    record TemplateRow(String name, String json) {}
    record RuleRow(String code, byte[] staff, boolean enabled, String json) {}
    record BindingRow(String code, byte[] staff) {}
    record StaffRow(byte[] staff, boolean enabled, String json, long version) {}

    int tableCount();
    int staffTableCount();
    List<TemplateRow> templates();
    TemplateRow lockTemplate(@Param("name") String name);
    void addTemplate(@Param("name") String name, @Param("json") String json);
    void updateTemplate(@Param("previous") String previous, @Param("name") String name, @Param("json") String json);
    void deleteTemplate(@Param("name") String name);
    List<RuleRow> overrides(@Param("deletions") boolean deletions);
    List<byte[]> overriddenStaff(@Param("code") String code);
    void removeOverride(@Param("code") String code, @Param("id") byte[] id);
    void addOverride(@Param("code") String code, @Param("id") byte[] id,
                     @Param("enabled") boolean enabled, @Param("json") String json);
    List<BindingRow> bindings(@Param("deletions") boolean deletions);
    List<StaffRow> staffDefaults();
    Long lockStaff(@Param("id") byte[] id);
    void removeStaff(@Param("id") byte[] id);
    void addStaff(@Param("id") byte[] id, @Param("enabled") boolean enabled, @Param("json") String json);
}
