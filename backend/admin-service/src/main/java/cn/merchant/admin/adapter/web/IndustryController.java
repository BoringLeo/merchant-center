package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.IndustryService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import cn.merchant.admin.application.IndustryService.*;
import cn.merchant.admin.domain.Industry;

@RestController
@RequestMapping("/api/admin")
public class IndustryController {
    private final IndustryService service;

    public IndustryController(IndustryService service) {
        this.service = service;
    }

    @GetMapping("/industries")
    public List<Industry> industries() {
        return service.industries();
    }

    @PostMapping(value = "/industries", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Industry create(@RequestBody Edit cmd) {
        return service.create(cmd);
    }

    @PatchMapping("/industries/{code}")
    public Industry edit(@PathVariable String code, @RequestBody Edit cmd) {
        return service.edit(code, cmd);
    }

    @PatchMapping(value="/welcome/defaults/{code}", consumes="application/json")
    public Industry defaults(@PathVariable String code, @RequestBody Defaults cmd) {
        return service.defaults(code, cmd);
    }

    @DeleteMapping(value="/industries/{code}", consumes="application/json")
    public Map<String,Boolean> deleteIndustry(@PathVariable String code, @RequestBody DeleteIndustry cmd) {
        service.deleteIndustry(code, cmd);
        return Map.of("deleted", true);
    }
}
