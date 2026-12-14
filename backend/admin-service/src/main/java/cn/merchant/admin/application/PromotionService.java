package cn.merchant.admin.application;

import cn.merchant.admin.domain.Promotion;
import cn.merchant.admin.domain.Industry;
import cn.merchant.admin.domain.gateway.IndustryGateway;
import cn.merchant.admin.domain.gateway.PromotionGateway;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.merchant.admin.domain.Industry.*;

@Service
public class PromotionService {
    private final IndustryGateway industries;
    private final PromotionGateway promotions;
    private final CatalogBindings bindings;
    private final StaffDirectory directory;
    private final Telemetry telemetry;

    public PromotionService(IndustryGateway industries, PromotionGateway promotions, CatalogBindings bindings,
                            StaffDirectory directory, Telemetry telemetry) {
        this.industries = industries;
        this.promotions = promotions;
        this.bindings = bindings;
        this.directory = directory;
        this.telemetry = telemetry;
    }

    public record Edit(String industryCode, List<String> staffIds, String pitch, Integer version) {}
    public record Revision(Integer version) {}

    private void requireInstalled() {
        if (!promotions.installed()) throw new BusinessException(503, "请先执行数据库迁移 009-promotions.sql");
    }

    public List<Promotion> list() {
        requireInstalled();
        return promotions.list();
    }

    private Promotion find(long id) {
        return promotions.find(id).orElseThrow(() -> new BusinessException(404, "推广配置不存在或已删除"));
    }

    private List<String> validate(List<String> ids) {
        var people = cleanStaff(ids, true);
        directory.validate(people);
        return people;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Promotion create(Edit input) {
        requireInstalled();
        String code = clean(input.industryCode(), "所属行业", 32, true).toUpperCase(Locale.ROOT);
        String pitch = clean(input.pitch(), "地推话术", 1000, true);
        var people = validate(input.staffIds());
        var parent = bindings.lock(code, null);
        boolean first = promotions.lockDefault(parent.code()) == null;
        long id = promotions.create(parent.code(), pitch, people, first);
        if (first) industries.project(parent.code(), pitch, people);
        telemetry.log("admin.promotion.created","INFO",Long.toString(id),parent.code());
        return find(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Promotion edit(long id, Edit input) {
        requireInstalled();
        String pitch = clean(input.pitch(), "地推话术", 1000, true);
        var people = validate(input.staffIds());
        var parent = bindings.lock(find(id).industryCode(), null);
        var current = find(id);
        current.checkVersion(input.version());
        current.checkParent(input.industryCode());
        promotions.update(id, pitch, people);
        if (current.isDefault()) industries.project(parent.code(), pitch, people);
        bindings.prune(parent.code(), current.isDefault() ? people : parent.staffIds());
        telemetry.log("admin.promotion.updated","INFO",current.id(),parent.code());
        return find(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Promotion setDefault(long id, Revision input) {
        requireInstalled();
        var target = find(id);
        target.checkVersion(input.version());
        validate(target.staffIds());
        var parent = bindings.lock(target.industryCode(), null);
        var current = find(id);
        current.checkVersion(input.version());
        if (current.isDefault()) return current;
        promotions.changeDefault(parent.code(), id);
        industries.project(parent.code(), current.pitch(), current.staffIds());
        telemetry.log("admin.promotion.default","INFO",current.id(),parent.code());
        return find(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(long id, Revision input) {
        requireInstalled();
        var parent = bindings.lock(find(id).industryCode(), null);
        var current = find(id);
        current.checkVersion(input.version());
        current.ensureDeletable(promotions.hasAlternatives(parent.code(), id));
        promotions.markDeleted(id);
        if (current.isDefault()) industries.project(parent.code(), "", List.of());
        bindings.prune(parent.code(), current.isDefault() ? List.of() : parent.staffIds());
        telemetry.log("admin.promotion.deleted","INFO",current.id(),parent.code());
    }
}
