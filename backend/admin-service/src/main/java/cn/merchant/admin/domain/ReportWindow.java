package cn.merchant.admin.domain;

import static cn.merchant.common.domain.BusinessException.invalid;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** The snapshot time stays fixed across pages. The end date includes its entire Beijing day. */
public record ReportWindow(Instant from, Instant asOf, Instant endExclusive) {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");

    public static ReportWindow hours(int hours, Instant until) {
        if (hours < 1 || hours > 720) throw invalid("时间范围请选 1 至 720 小时");
        Instant now = Instant.now();
        Instant snapshot = until == null || until.isAfter(now) ? now : until;
        return new ReportWindow(snapshot.minus(hours, ChronoUnit.HOURS), snapshot, null);
    }

    public static ReportWindow dates(LocalDate start, LocalDate end, int hours, Instant until) {
        if ((start == null) != (end == null) || (start != null && start.isAfter(end))) {
            throw invalid("请填写有效的起止日期");
        }
        ReportWindow recent = hours(hours, until);
        if (start == null) return recent;
        if (end.equals(LocalDate.MAX)) throw invalid("请填写有效的起止日期");
        return new ReportWindow(start.atStartOfDay(BUSINESS_ZONE).toInstant(), recent.asOf(),
                end.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
    }
}
