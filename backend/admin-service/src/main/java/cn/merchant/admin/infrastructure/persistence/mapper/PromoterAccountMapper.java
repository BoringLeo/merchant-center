package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.domain.gateway.PromoterAccountGateway.Activity;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway.PerformanceFilter;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PromoterAccountMapper {
    record AccountRow(String id, String displayName, int enabled, String phone, Instant lastLoginAt) {}
    record AccountFilter(String keyword, String phone, Integer enabled) {}

    long countAccounts(@Param("filter") AccountFilter filter);
    List<AccountRow> accounts(@Param("filter") AccountFilter filter, @Param("limit") int limit,
                              @Param("offset") long offset);
    Optional<AccountRow> lock(@Param("id") String id);
    int update(@Param("row") AccountRow row);
    boolean exists(@Param("id") String id);
    long countActivities(@Param("filter") PerformanceFilter filter);
    List<Activity> activities(@Param("filter") PerformanceFilter filter, @Param("limit") int limit,
                              @Param("offset") long offset);
}
