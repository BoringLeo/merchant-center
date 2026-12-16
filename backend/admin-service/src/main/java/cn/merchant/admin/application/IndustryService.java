package cn.merchant.admin.application;

import cn.merchant.admin.domain.Industry;
import cn.merchant.admin.domain.gateway.IndustryGateway;
import cn.merchant.admin.domain.gateway.PromotionGateway;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import static cn.merchant.common.domain.BusinessException.invalid;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.merchant.admin.domain.Industry.*;

@Service
public class IndustryService {
    private final IndustryGateway industries;
    private final PromotionGateway promotions;
    private final CatalogBindings bindings;
    private final StaffDirectory directory;
    private final Telemetry telemetry;

    public IndustryService(IndustryGateway industries, PromotionGateway promotions, CatalogBindings bindings,
                           StaffDirectory directory, Telemetry telemetry) {
        this.industries = industries;
        this.promotions = promotions;
        this.bindings = bindings;
        this.directory = directory;
        this.telemetry = telemetry;
    }

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties({"welcomeText","welcomeImage","groupId","staffCount","codeLockReason"})
    public record Edit(String code,String name,String pitch,List<String> staffIds,Boolean enabled,Integer version) {}
    public record Defaults(Integer version,String welcomeText,String groupId,String welcomeImage) {}
    public record DeleteIndustry(Integer version) {}

    public List<Industry> industries() { return industries.visible(); }

    private Industry industry(String code) { return industries.find(code).orElseThrow(CatalogBindings::missing); }

    private void requireVersion(Integer version) {
        if (version == null || version < 0) throw invalid("缺少有效的配置版本");
    }

    private static boolean metadataOnly(Edit cmd) {
        return cmd.pitch()==null && cmd.staffIds()==null;
    }

    private static Settings settings(Edit cmd, boolean split) {
        if (cmd.enabled()==null) throw invalid("请选择行业启停状态");
        String name = clean(cmd.name(), "行业名称", 64, true);
        boolean required = cmd.enabled() && !(split && metadataOnly(cmd));
        String pitch = clean(cmd.pitch(), "地推话术", 1000, required);
        return new Settings(name,pitch,cleanStaff(cmd.staffIds(),required),cmd.enabled());
    }

    @Transactional
    public Industry create(Edit cmd) {
        boolean split = promotions.installed();
        // New identifiers are owned by the server, including requests from older forms.
        String code = (split ? "IND-" : "IND_") + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        Settings fields = settings(cmd, split);
        directory.validate(fields.people());
        industries.create(code, fields);
        if (split) syncLegacy(code, fields.pitch(), fields.people());
        telemetry.log("admin.industry.created","INFO",code,"已创建行业配置");
        return industry(code);
    }

    private String renameIfUnused(Industry current, String requested, boolean split) {
        if (requested == null || requested.equals(current.code())) return current.code();
        String next = normalizeCode(requested, split);
        if (next.equals(current.code())) return current.code();
        // Re-read all references under the parent lock, regardless of what the client reported.
        String reason = industry(current.code()).codeLockReason();
        if (!reason.isEmpty()) throw new BusinessException(409, reason);
        industries.rename(current.code(), next);
        telemetry.log("admin.industry.renamed","INFO",next,"原编码="+current.code());
        return next;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Industry edit(String code, Edit cmd) {
        requireVersion(cmd.version());
        boolean split = promotions.installed();
        Settings fields = settings(cmd, split);
        if (split && metadataOnly(cmd)) {
            Industry current = bindings.lock(code, cmd.version());
            String savedCode = renameIfUnused(current, cmd.code(), true);
            industries.updateMetadata(savedCode, fields.name(), fields.enabled());
            telemetry.log("admin.industry.updated","INFO",savedCode,"已更新行业名称或启停状态");
            return industry(savedCode);
        }
        // Check the local staff directory before acquiring locks. Disabled industries may still contain former employees.
        if (fields.enabled()) directory.validate(fields.people());
        else if (!fields.people().isEmpty()) {
            var existing = industry(code).staffIds();
            directory.validate(fields.people().stream().filter(id -> !existing.contains(id)).toList());
        }
        Industry before = bindings.lock(code, cmd.version());
        String savedCode = renameIfUnused(before, cmd.code(), split);
        if (!industries.update(savedCode, fields, cmd.version()))
            throw new BusinessException(409, "此配置已被修改，请重新载入后编辑");
        if (split && (!before.pitch().equals(fields.pitch()) || !before.staffIds().equals(fields.people())))
            syncLegacy(savedCode, fields.pitch(), fields.people());
        bindings.prune(savedCode, fields.people());
        telemetry.log("admin.industry.updated","INFO",savedCode,"已更新行业配置版本");
        return industry(savedCode);
    }

    private void syncLegacy(String code, String pitch, List<String> people) {
        Long id = promotions.lockDefault(code);
        if (pitch.isBlank() || people.isEmpty()) {
            if (id != null) throw new BusinessException(409, "请在推广配置中删除默认配置");
            return;
        }
        if (id == null) promotions.create(code, pitch, people, true);
        else promotions.update(id, pitch, people);
    }

    @Transactional
    public Industry defaults(String code, Defaults cmd) {
        requireVersion(cmd.version());
        Industry current = bindings.lock(code, cmd.version());
        var fields = current.defaults(cmd.welcomeText(), cmd.groupId(), cmd.welcomeImage());
        industries.setDefaults(current.code(), fields, current.version());
        telemetry.log("admin.welcome.defaults","INFO",current.code(),"已更新默认欢迎消息");
        return industry(current.code());
    }

    @Transactional
    public void deleteIndustry(String code, DeleteIndustry cmd) {
        requireVersion(cmd.version());
        if (!industries.supportsDeletion()) throw new BusinessException(503, "请先执行数据库迁移 005-industry-delete.sql");
        Industry item = bindings.lock(code, cmd.version());
        item.requireDisabled();
        industries.markDeleted(item.code());
        industries.bumpVersion(item.code());
        telemetry.log("admin.industry.deleted","INFO",item.code(),"已删除停用行业，保留历史关联");
    }
}
