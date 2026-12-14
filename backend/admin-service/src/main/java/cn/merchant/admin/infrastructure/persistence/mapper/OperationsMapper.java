package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.domain.LogFilter;
import cn.merchant.admin.domain.ReportWindow;
import cn.merchant.admin.domain.gateway.OperationsGateway;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** Read-only projections map directly to the reporting port. */
@Mapper
public interface OperationsMapper extends OperationsGateway {
    @Override
    Business business(@Param("window") ReportWindow window);

    @Override
    List<Activity> activity(@Param("window") ReportWindow window, @Param("service") String service,
                            @Param("events") List<String> events);

    @Override
    List<ChannelFact> claims(@Param("window") ReportWindow window, @Param("limit") int limit, @Param("offset") int offset);

    @Override
    List<ChannelFact> channels(@Param("window") ReportWindow window, @Param("limit") int limit, @Param("offset") int offset);

    @Override
    Traffic traffic(@Param("filter") LogFilter filter, @Param("errors") List<String> errors);

    @Override
    List<ServiceRow> services(@Param("filter") LogFilter filter, @Param("errors") List<String> errors);

    @Override
    List<Bucket> trend(@Param("filter") LogFilter filter, @Param("boundaries") List<Instant> boundaries,
                       @Param("lastSlot") int lastSlot);

    @Override
    List<LogRow> events(@Param("filter") LogFilter filter, @Param("levels") List<String> levels,
                        @Param("limit") int limit, @Param("offset") int offset);
}
