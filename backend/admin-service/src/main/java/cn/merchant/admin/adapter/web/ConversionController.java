package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.ConversionService;
import cn.merchant.admin.application.ConversionService.ConversionPage;
import cn.merchant.admin.domain.gateway.ConversionGateway.Dimensions;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class ConversionController {
    private final ConversionService service;

    public ConversionController(ConversionService service) {
        this.service = service;
    }

    @GetMapping("/conversion-options")
    public Dimensions options() {
        return service.options();
    }

    @GetMapping("/conversions")
    public ConversionPage records(@RequestParam(required = false) LocalDate from,
                                  @RequestParam(required = false) LocalDate to,
                                  @RequestParam(defaultValue = "24") int hours,
                                  @RequestParam(defaultValue = "") String promoter,
                                  @RequestParam(defaultValue = "") String industry,
                                  @RequestParam(defaultValue = "") String staff,
                                  @RequestParam(defaultValue = "") String type,
                                  @RequestParam(defaultValue = "0") int offset,
                                  @RequestParam(required = false) Instant until,
                                  @RequestParam(defaultValue = "active") String view) {
        return service.records(from, to, hours, promoter, industry, staff, type, offset, until, view);
    }
}
