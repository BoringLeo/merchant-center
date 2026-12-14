package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.domain.ConversionFilter;
import cn.merchant.admin.domain.gateway.ConversionGateway.Fact;
import cn.merchant.admin.domain.gateway.ConversionGateway.Option;
import cn.merchant.admin.domain.gateway.ConversionGateway.Totals;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ConversionMapper {
    List<Option> promoters();
    List<Option> industries();
    List<String> staff();
    boolean profilesInstalled();
    Totals totals(@Param("filter") ConversionFilter filter);
    List<Fact> records(@Param("filter") ConversionFilter filter, @Param("type") String type,
                       @Param("offset") int offset, @Param("limit") int limit, @Param("profiles") boolean profiles);
}
