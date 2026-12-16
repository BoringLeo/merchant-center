package cn.merchant.admin.application;

import cn.merchant.admin.domain.gateway.WelcomeGateway;
import cn.merchant.admin.domain.gateway.StaffRoster.Option;
import static cn.merchant.admin.domain.Welcome.*;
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


@Service
public class WelcomeService {
    private final IndustryGateway industries;
    private final PromotionGateway promotions;
    private final WelcomeGateway welcome;
    private final CatalogBindings bindings;
    private final StaffDirectory directory;
    private final Telemetry telemetry;

    public WelcomeService(IndustryGateway industries, PromotionGateway promotions, WelcomeGateway welcome,
                          CatalogBindings bindings, StaffDirectory directory, Telemetry telemetry) {
        this.industries = industries;
        this.promotions = promotions;
        this.welcome = welcome;
        this.bindings = bindings;
        this.directory = directory;
        this.telemetry = telemetry;
    }

    private void requireInstalled() {
        if (!welcome.installed()) throw new BusinessException(503, "请先执行数据库迁移 004-welcome.sql");
    }

    @Transactional(readOnly = true)
    public Snapshot read() {
        if (!welcome.installed()) return new Snapshot(false, List.of(), List.of(), null, List.of(), List.of(), List.of());
        // Read versions before overrides. A concurrent edit must fail its version check.
        return snapshot(industries.visible(), directory.options());
    }

    // Mutation responses only need settings. Never reload the roster for template edits.
    private Snapshot snapshot() {
        return snapshot(null, null);
    }

    private Snapshot snapshot(List<Industry> catalog, List<Option> staff) {
        boolean deletions = industries.supportsDeletion();
        return new Snapshot(true, welcome.templates(), welcome.overrides(deletions),
                welcome.staffInstalled() ? welcome.staffDefaults() : null,
                promotions.installed() ? welcome.bindings(deletions) : List.of(), catalog, staff);
    }

    private String lockTemplate(Template previous) {
        String name = templateName(previous);
        if (previous.parts() == null) throw invalid("请提供原模板内容");
        if (welcome.lockTemplate(name).filter(previous::equals).isEmpty())
            throw new BusinessException(409, "模板已被修改或删除，请刷新模板列表");
        return name;
    }

    @Transactional
    public Snapshot save(Template input) {
        requireInstalled();
        welcome.addTemplate(new Template(templateName(input), normalize(input.parts(), true)));
        telemetry.log("admin.welcome.template","INFO","","已新增欢迎语模板");
        return snapshot();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Snapshot editTemplate(TemplateChange input) {
        requireInstalled();
        var updated = new Template(templateName(input.updated()), normalize(input.updated().parts(), true));
        welcome.updateTemplate(lockTemplate(input.previous()), updated);
        telemetry.log("admin.welcome.template.update","INFO","","已修改欢迎语模板");
        return snapshot();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Snapshot deleteTemplate(Template previous) {
        requireInstalled();
        welcome.deleteTemplate(lockTemplate(previous));
        telemetry.log("admin.welcome.template.delete","INFO","","已删除欢迎语模板");
        return snapshot();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Snapshot batch(Batch input) {
        requireInstalled();
        String code = input.industryCode();
        if (code == null || !code.matches("[A-Za-z0-9_-]{1,32}") || input.version()==null || input.version()<0)
            throw invalid("请选择行业并载入有效的配置版本");
        if (input.staffIds()==null || input.staffIds().isEmpty() || input.staffIds().size()>100)
            throw invalid("每次请选择 1 至 100 名客服");
        boolean reset = Boolean.TRUE.equals(input.reset());
        if (!reset && input.enabled()==null) throw invalid("请选择欢迎语启停状态");
        var parts = reset ? List.<String>of() : normalize(input.parts(), input.enabled());
        var industry = bindings.lock(code, input.version());
        var selected = recipients(input.staffIds(), bindings.assigned(industry.code(), industry.staffIds()));
        if (!reset) directory.validate(input.staffIds());
        for (String id : selected) {
            welcome.removeOverride(industry.code(), id);
            if (!reset) welcome.addOverride(new Rule(industry.code(), id, input.enabled(), parts));
        }
        industries.bumpVersion(industry.code());
        String action = reset ? "撤销行业专属" : input.enabled() ? "启用" : "停用";
        telemetry.log("admin.welcome.batch","INFO",industry.code(),action+"，客服数 "+selected.size());
        return snapshot();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Snapshot staff(StaffBatch input) {
        requireInstalled();
        if (!welcome.staffInstalled()) throw new BusinessException(503, "请先执行数据库迁移 011-staff-settings.sql");
        if (input.accounts()==null || input.accounts().isEmpty() || input.accounts().size()>100)
            throw invalid("每次请选择 1 至 100 名客服");
        boolean reset = Boolean.TRUE.equals(input.reset());
        if (!reset && input.enabled()==null) throw invalid("请选择欢迎语启停状态");
        var parts = reset ? List.<String>of() : normalize(input.parts(), input.enabled());
        var versions = new TreeMap<String,Long>();
        for (var account : input.accounts()) {
            if (account==null || account.staffId()==null || account.version()==null || account.version()<0
                    || versions.put(account.staffId(), account.version())!=null)
                throw invalid("客服或版本无效，请刷新后重新选择");
        }
        directory.validate(List.copyOf(versions.keySet()));

        // Parent rows first, then individual members in a deterministic order.
        var affected = industries.lockVisible().stream()
                .filter(row -> !Collections.disjoint(row.staffIds(), versions.keySet()))
                .map(Industry::code).toList();
        for (var entry : versions.entrySet()) {
            Long current = welcome.lockStaff(entry.getKey());
            if (!Objects.equals(entry.getValue(), current == null ? 0L : current)) throw stale();
        }
        for (var entry : versions.entrySet()) {
            String id = entry.getKey();
            if (entry.getValue() > 0) welcome.removeStaff(id);
            if (!reset) welcome.addStaff(id, input.enabled(), parts);
        }
        affected.forEach(industries::bumpVersion);
        String action = reset ? "恢复行业默认" : input.enabled() ? "启用" : "停用";
        telemetry.log("admin.welcome.staff","INFO","",action+"，客服数 "+versions.size());
        return snapshot();
    }
}
