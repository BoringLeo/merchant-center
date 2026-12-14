package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.WelcomeService;
import org.springframework.web.bind.annotation.*;
import cn.merchant.admin.domain.Welcome.*;

@RestController
@RequestMapping("/api/admin/welcome")
public class WelcomeController {
    private final WelcomeService service;

    public WelcomeController(WelcomeService service) {
        this.service = service;
    }

    @GetMapping
    public Snapshot read() {
        return service.read();
    }

    @PostMapping(value="/templates", consumes="application/json")
    public Snapshot save(@RequestBody Template input) {
        return service.save(input);
    }

    @PatchMapping(value="/templates", consumes="application/json")
    public Snapshot editTemplate(@RequestBody TemplateChange input) {
        return service.editTemplate(input);
    }

    @DeleteMapping(value="/templates", consumes="application/json")
    public Snapshot deleteTemplate(@RequestBody Template previous) {
        return service.deleteTemplate(previous);
    }

    @PostMapping(value="/batch", consumes="application/json")
    public Snapshot batch(@RequestBody Batch input) {
        return service.batch(input);
    }

    @PostMapping(value="/staff", consumes="application/json")
    public Snapshot staff(@RequestBody StaffBatch input) {
        return service.staff(input);
    }
}
