package cn.merchant.admin.application;

import cn.merchant.admin.domain.ConversionFilter;
import cn.merchant.admin.domain.Masking;
import cn.merchant.admin.domain.ReportWindow;
import cn.merchant.admin.domain.gateway.ConversionGateway;
import cn.merchant.admin.domain.gateway.ConversionGateway.Dimensions;
import cn.merchant.admin.domain.gateway.ConversionGateway.Fact;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static cn.merchant.common.domain.BusinessException.invalid;

@Service
public class ConversionService {
    private static final int PAGE_SIZE = 40;
    private final ConversionGateway gateway;

    public ConversionService(ConversionGateway gateway) {
        this.gateway = gateway;
    }

    public record Conversion(String type, Instant at, String merchant, String merchantName, String promoter,
                             String promoterName, String industry, String industryName, String staff,
                             String channel, String groupId, String staffName, String relationStatus) {
        static Conversion from(Fact row) {
            return new Conversion(row.type(), row.at(), Masking.mask(row.merchantKey()), row.merchantName(),
                    row.promoter(), row.promoterName(), row.industry(), row.industryName(), row.staff(),
                    row.channel(), row.groupId(), row.staffName(), row.relationStatus());
        }
    }
    public record ConversionPage(Instant asOf, long friends, long joined, List<Conversion> items, boolean hasMore) {}

    public Dimensions options() {
        return gateway.options();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ConversionPage records(LocalDate from, LocalDate to, int hours, String promoter, String industry,
                                  String staff, String type, int offset, Instant until) {
        if (offset < 0 || offset > 100_000 || hours < 1 || hours > 720) throw invalid("查询范围不正确");
        if (!type.isEmpty() && !List.of("joined", "friend").contains(type)) throw invalid("未知转化类型");
        var window = ReportWindow.dates(from, to, hours, until);
        var filter = new ConversionFilter(window, promoter, industry, staff);
        // Changing the selected tab filters the rows only. Both tab totals use the same snapshot.
        var totals = gateway.totals(filter);
        var rows = gateway.records(filter, type, offset, PAGE_SIZE + 1);
        return new ConversionPage(window.asOf(), totals.friends(), totals.joined(),
                rows.stream().limit(PAGE_SIZE).map(Conversion::from).toList(), rows.size() > PAGE_SIZE);
    }
}
