package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.PromoterSummaryService;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import cn.merchant.admin.application.PromoterSummaryService.*;
import cn.merchant.admin.domain.gateway.PromoterSummaryGateway.Promoter;

@RestController
@RequestMapping("/api/admin")
public class PromoterSummaryController {
    private final PromoterSummaryService service;

    public PromoterSummaryController(PromoterSummaryService service) {
        this.service = service;
    }

    @GetMapping("/promoters")
    public List<Promoter> promoters() {
        return service.promoters();
    }

    @PatchMapping("/promoters/{id}")
    public Promoter toggle(@PathVariable String id, @RequestBody Toggle cmd) {
        return service.toggle(id, cmd);
    }

    @GetMapping("/promoters/{id}")
    public PromoterDetails details(@PathVariable String id) {
        return service.details(id);
    }
}
