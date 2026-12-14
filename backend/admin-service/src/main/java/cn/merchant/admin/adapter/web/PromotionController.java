package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.PromotionService;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import cn.merchant.admin.application.PromotionService.*;
import cn.merchant.admin.domain.Promotion;

@RestController
@RequestMapping("/api/admin/promotions")
public class PromotionController {
    private final PromotionService service;

    public PromotionController(PromotionService service) {
        this.service = service;
    }

    @GetMapping
    public List<Promotion> list() {
        return service.list();
    }

    @PostMapping(consumes="application/json")
    @ResponseStatus(HttpStatus.CREATED)
    public Promotion create(@RequestBody Edit input) {
        return service.create(input);
    }

    @PatchMapping(value="/{id}",consumes="application/json")
    public Promotion edit(@PathVariable long id, @RequestBody Edit input) {
        return service.edit(id, input);
    }

    @PatchMapping(value="/{id}/default",consumes="application/json")
    public Promotion setDefault(@PathVariable long id, @RequestBody Revision input) {
        return service.setDefault(id, input);
    }

    @DeleteMapping(value="/{id}",consumes="application/json")
    public Map<String,Boolean> delete(@PathVariable long id, @RequestBody Revision input) {
        service.delete(id, input);
        return Map.of("deleted", true);
    }
}
