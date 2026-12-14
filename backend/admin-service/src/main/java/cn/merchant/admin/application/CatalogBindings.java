package cn.merchant.admin.application;

import cn.merchant.admin.domain.Industry;
import cn.merchant.admin.domain.gateway.IndustryGateway;
import cn.merchant.admin.domain.gateway.PromotionGateway;
import cn.merchant.admin.domain.gateway.WelcomeGateway;
import cn.merchant.common.domain.BusinessException;
import java.util.*;
import org.springframework.stereotype.Component;

/** All catalog writers take the industry lock before changing dependent rows. */
@Component
public class CatalogBindings {
    private final IndustryGateway industries;
    private final PromotionGateway promotions;
    private final WelcomeGateway welcome;

    public CatalogBindings(IndustryGateway industries, PromotionGateway promotions, WelcomeGateway welcome) {
        this.industries = industries;
        this.promotions = promotions;
        this.welcome = welcome;
    }

    public Industry lock(String code, Integer version) {
        var item = industries.lock(code).orElseThrow(CatalogBindings::missing);
        item.checkVersion(version);
        return item;
    }

    public static BusinessException missing() { return new BusinessException(404, "记录不存在"); }

    public Set<String> assigned(String code, List<String> defaults) {
        Set<String> ids = new HashSet<>(defaults);
        if (promotions.installed()) ids.addAll(promotions.staff(code));
        return ids;
    }

    // A removed employee should not silently regain a stale welcome message on re-assignment.
    public void prune(String code, List<String> defaults) {
        if (!welcome.installed()) return;
        var retained = assigned(code, defaults);
        for (String id : welcome.overriddenStaff(code)) {
            if (!retained.contains(id)) welcome.removeOverride(code, id);
        }
    }
}
