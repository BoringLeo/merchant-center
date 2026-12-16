package cn.merchant.admin.adapter.job;

import cn.merchant.admin.domain.gateway.StaffRoster;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class StaffSyncJob {
    private final StaffRoster.Remote remote;
    private final StaffRoster.Local local;
    private final Telemetry telemetry;

    public StaffSyncJob(StaffRoster.Remote remote, StaffRoster.Local local, Telemetry telemetry) {
        this.remote = remote;
        this.local = local;
        this.telemetry = telemetry;
    }

    @Scheduled(fixedDelayString = "${WECOM_STAFF_SYNC_DELAY_MS:300000}")
    public void sync() {
        if (!remote.configured()) return;
        try {
            // No transaction or table lock while contacting WeCom. An explicit empty list
            // revokes all eligibility, but a transport/API/validation error keeps the old list.
            var members = remote.options();
            local.replace(members);
            telemetry.log("admin.staff.sync", "INFO", "", "企微客服同步完成，可接待人数 " + members.size());
        } catch (RuntimeException error) {
            String reason = error instanceof BusinessException ? error.getMessage() : "请检查数据库连接和迁移 013-staff.sql";
            telemetry.log("admin.staff.sync.failed", "WARN", "", "同步失败，保留上次名单。" + reason);
        }
    }
}
