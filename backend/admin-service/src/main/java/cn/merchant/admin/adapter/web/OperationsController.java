package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.OperationsService;
import cn.merchant.admin.application.OperationsService.ChannelPage;
import cn.merchant.admin.application.OperationsService.EventPage;
import cn.merchant.admin.application.OperationsService.Snapshot;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
public class OperationsController {
    private final OperationsService operations;

    public OperationsController(OperationsService operations) {
        this.operations = operations;
    }

    @GetMapping("/dashboard")
    public Snapshot overview(@RequestParam(defaultValue = "24") int hours,
                             @RequestParam(defaultValue = "all") String service,
                             @RequestAttribute("adminMenus") List<String> menus) {
        return operations.dashboard(hours, service, menus);
    }

    @GetMapping("/dashboard/details")
    public ChannelPage details(@RequestParam String type, @RequestParam(defaultValue = "24") int hours,
                               @RequestParam(defaultValue = "0") int offset, @RequestParam(required = false) Instant until) {
        return operations.details(type, hours, offset, until);
    }

    @SuperAdminOnly
    @GetMapping("/events")
    public EventPage events(@RequestParam(defaultValue = "24") int hours,
                            @RequestParam(defaultValue = "all") String service,
                            @RequestParam(defaultValue = "") String event, @RequestParam(defaultValue = "") String trace,
                            @RequestParam(defaultValue = "") String level, @RequestParam(defaultValue = "") String q,
                            @RequestParam(defaultValue = "0") int offset, @RequestParam(required = false) Instant until,
                            @RequestParam(defaultValue = "false") boolean exact) {
        return operations.events(hours, service, event, trace, level, q, offset, until, exact);
    }
}
