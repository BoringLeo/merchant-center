package cn.merchant.admin.domain.gateway;

import cn.merchant.admin.domain.PromoterAccount;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PromoterAccountGateway {
    record SearchFilter(String keyword, String phone, Boolean enabled) {}
    record PerformanceFilter(String promoterId, boolean joined, Instant asOf, String keyword) {}
    record Activity(String merchantKey, String merchantName, String staff, String groupId, Instant at, String staffName) {}

    long countAccounts(SearchFilter filter);
    List<PromoterAccount> accounts(SearchFilter filter, int limit, long offset);
    Optional<PromoterAccount> lock(String id);
    void update(PromoterAccount account);
    boolean exists(String id);
    long countActivities(PerformanceFilter filter);
    List<Activity> activities(PerformanceFilter filter, int limit, long offset);
}
