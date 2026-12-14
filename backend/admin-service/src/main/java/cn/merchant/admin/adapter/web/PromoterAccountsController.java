package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.PromoterAccountService;
import cn.merchant.admin.application.PromoterAccountService.Accounts;
import cn.merchant.admin.application.PromoterAccountService.EditAccount;
import cn.merchant.admin.application.PromoterAccountService.Performance;
import cn.merchant.admin.application.PromoterAccountService.PerformanceQuery;
import cn.merchant.admin.application.PromoterAccountService.Search;
import java.util.Map;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/promoter-accounts")
public class PromoterAccountsController {
    private final PromoterAccountService accounts;

    public PromoterAccountsController(PromoterAccountService accounts) {
        this.accounts = accounts;
    }

    // Keep phone number searches out of access logs.
    @PostMapping("/search")
    public Accounts search(@RequestBody Search input) {
        return accounts.search(input);
    }

    @PatchMapping("/{id}")
    public Map<String, Boolean> edit(@PathVariable String id, @RequestBody EditAccount input) {
        accounts.edit(id, input);
        return Map.of("ok", true);
    }

    @PostMapping("/{id}/performance")
    public Performance performance(@PathVariable String id, @RequestBody PerformanceQuery input) {
        return accounts.performance(id, input);
    }
}
