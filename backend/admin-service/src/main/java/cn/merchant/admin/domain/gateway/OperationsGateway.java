package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.LogFilter;
import cn.merchant.admin.domain.ReportWindow;
import java.time.Instant;
import java.util.List;

public interface OperationsGateway {
    record LogRow(long id, String service, String event, String level, String trace, String entity, String detail,
                  Instant createdAt) {}
    record ServiceRow(String name, long events, long errors, Instant lastSeen) {}
    record Traffic(long requests, long events, long errors) {}
    record Business(long claims, long channels, long friends, long joined) {}
    record Activity(String event, long total) {}
    record Bucket(int slot, long total) {}
    record ChannelFact(Instant at, String channel, String promoter, String promoterName, String industry,
                       String industryName, String staff, String groupId, String status, String requestKey) {}

    Business business(ReportWindow window);
    List<Activity> activity(ReportWindow window, String service, List<String> events);
    List<ChannelFact> claims(ReportWindow window, int limit, int offset);
    List<ChannelFact> channels(ReportWindow window, int limit, int offset);
    Traffic traffic(LogFilter filter, List<String> errors);
    List<ServiceRow> services(LogFilter filter, List<String> errors);
    List<Bucket> trend(LogFilter filter, List<Instant> boundaries, int lastSlot);
    List<LogRow> events(LogFilter filter, List<String> levels, int limit, int offset);
}
