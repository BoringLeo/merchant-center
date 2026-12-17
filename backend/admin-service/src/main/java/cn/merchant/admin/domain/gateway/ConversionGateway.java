package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.ConversionFilter;
import java.time.Instant;
import java.util.List;

public interface ConversionGateway {
    record Option(String value, String label) {}
    record Dimensions(List<Option> promoters, List<Option> industries, List<String> staff) {}
    record Totals(long friends, long joined) {}
    record Fact(String type, Instant at, String merchantKey, String merchantName, String promoter,
                String promoterName, String industry, String industryName, String staff, String channel,
                String groupId, String staffName, String relationStatus, String actionType, String sourceType) {}

    Dimensions options();
    Totals totals(ConversionFilter filter);
    List<Fact> records(ConversionFilter filter, String type, int offset, int limit);
}
