package cn.merchant.admin.adapter.web;

import cn.merchant.admin.application.StaffDirectory;
import cn.merchant.admin.domain.gateway.StaffRoster.Option;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StaffController {
    private final StaffDirectory directory;

    public StaffController(StaffDirectory directory) {
        this.directory = directory;
    }

    @GetMapping("/api/admin/staff-options")
    public List<Option> options() {
        return directory.options();
    }
}
