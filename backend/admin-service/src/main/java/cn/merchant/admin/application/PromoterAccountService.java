package cn.merchant.admin.application;

import cn.merchant.admin.domain.Masking;
import cn.merchant.admin.domain.PromoterAccount;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway.Activity;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway.PerformanceFilter;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway.SearchFilter;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static cn.merchant.common.domain.BusinessException.invalid;

@Service
public class PromoterAccountService {
    private static final int PAGE_SIZE = 15;
    private final PromoterAccountGateway gateway;
    private final Telemetry telemetry;

    public PromoterAccountService(PromoterAccountGateway gateway, Telemetry telemetry) {
        this.gateway = gateway;
        this.telemetry = telemetry;
    }

    public record Search(String keyword, String status, Integer page) {}
    public record EditAccount(String name, String phone, Boolean enabled,
                              String previousName, String previousPhone, Boolean previousEnabled) {}
    public record PerformanceQuery(String type, String keyword, Integer page, Instant asOf) {}
    public record Account(String id, String name, boolean enabled, String phone, Instant lastLoginAt) {
        static Account from(PromoterAccount account) {
            return new Account(account.id(), account.name(), account.enabled(), account.phone(), account.lastLoginAt());
        }
    }
    public record Accounts(List<Account> items, long total, int page) {}
    public record Detail(String merchant, String merchantName, String staff, String groupId, Instant at, String staffName) {
        static Detail from(Activity row) {
            return new Detail(Masking.mask(row.merchantKey()), row.merchantName(), row.staff(), row.groupId(), row.at(), row.staffName());
        }
    }
    public record Performance(List<Detail> items, long friends, long joined, long total, int page, Instant asOf) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Accounts search(Search input) {
        String term = keyword(input.keyword());
        Boolean enabled = switch (Objects.toString(input.status(), "")) {
            case "" -> null;
            case "enabled" -> true;
            case "disabled" -> false;
            default -> throw invalid("账号状态不正确");
        };
        String digits = term.replaceAll("[\\s-]", "").replaceFirst("^\\+86", "");
        var filter = new SearchFilter(term, digits.matches("[0-9]+") ? digits : null, enabled);
        long total = gateway.countAccounts(filter);
        int page = page(input.page(), total);
        var items = gateway.accounts(filter, PAGE_SIZE, (page - 1L) * PAGE_SIZE).stream().map(Account::from).toList();
        return new Accounts(items, total, page);
    }

    @Transactional
    public void edit(String id, EditAccount input) {
        var change = new PromoterAccount.Change(input.name(), input.phone(), input.enabled(),
                input.previousName(), input.previousPhone(), input.previousEnabled());
        var current = gateway.lock(id).orElseThrow(PromoterAccountService::missing);
        var next = current.apply(change);
        if (current.equals(next)) return;

        gateway.update(next);
        if (!current.name().equals(next.name())) {
            telemetry.log("admin.promoter.name", "INFO", id, "已更新地推账号名");
        }
        if (!Objects.equals(current.phone(), next.phone())) {
            telemetry.log("admin.promoter.phone", "INFO", id, next.phone() == null ? "已清空联系手机号" : "已更新联系手机号");
        }
        if (current.enabled() != next.enabled()) {
            telemetry.log(next.enabled() ? "admin.promoter.enabled" : "admin.promoter.disabled",
                    "INFO", id, "运营已更新地推账号状态");
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Performance performance(String id, PerformanceQuery input) {
        boolean groups = "joined".equals(input.type());
        if (!groups && !"friend".equals(input.type())) throw invalid("请选择加企微或进群");
        String term = keyword(input.keyword());
        if (!gateway.exists(id)) throw missing();
        Instant now = Instant.now();
        Instant asOf = input.asOf() == null || input.asOf().isAfter(now) ? now : input.asOf();

        // The two counters cover the full snapshot. Search narrows only the selected tab.
        long friends = gateway.countActivities(new PerformanceFilter(id, false, asOf, ""));
        long joined = gateway.countActivities(new PerformanceFilter(id, true, asOf, ""));
        var filter = new PerformanceFilter(id, groups, asOf, term);
        long total = term.isEmpty() ? (groups ? joined : friends) : gateway.countActivities(filter);
        int page = page(input.page(), total);
        var details = gateway.activities(filter, PAGE_SIZE, (page - 1L) * PAGE_SIZE).stream().map(Detail::from).toList();
        return new Performance(details, friends, joined, total, page, asOf);
    }

    private static String keyword(String value) {
        String term = value == null ? "" : value.strip();
        if (term.length() > 128) throw invalid("搜索内容不能超过 128 个字符");
        return term;
    }

    private static int page(Integer requested, long total) {
        if (requested == null) return 1;
        if (requested < 1) throw invalid("页码不正确");
        return (int) Math.min(requested, Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE));
    }

    private static BusinessException missing() {
        return new BusinessException(404, "地推人员账号不存在");
    }
}
