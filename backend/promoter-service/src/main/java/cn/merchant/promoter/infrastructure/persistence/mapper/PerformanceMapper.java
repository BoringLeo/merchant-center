package cn.merchant.promoter.infrastructure.persistence.mapper;

import cn.merchant.promoter.domain.gateway.PerformanceGateway.Anchor;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Detail;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Scope;
import cn.merchant.promoter.domain.gateway.PerformanceGateway.Summary;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PerformanceMapper {
    Summary summary(@Param("owner") String owner, @Param("start") Instant start, @Param("end") Instant end);
    long count(@Param("scope") Scope scope, @Param("profiles") boolean profiles);
    List<String> keysAt(@Param("scope") Scope scope, @Param("profiles") boolean profiles, @Param("at") Instant at);
    List<Detail> list(@Param("scope") Scope scope, @Param("profiles") boolean profiles, @Param("anchor") Anchor anchor,
                      @Param("limit") int limit, @Param("offset") int offset);
}
