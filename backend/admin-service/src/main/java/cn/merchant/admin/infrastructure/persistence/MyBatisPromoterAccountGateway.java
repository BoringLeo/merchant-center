package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.PromoterAccount;
import cn.merchant.admin.domain.gateway.PromoterAccountGateway;
import cn.merchant.admin.infrastructure.persistence.mapper.PromoterAccountMapper;
import cn.merchant.admin.infrastructure.persistence.mapper.PromoterAccountMapper.AccountFilter;
import cn.merchant.admin.infrastructure.persistence.mapper.PromoterAccountMapper.AccountRow;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisPromoterAccountGateway implements PromoterAccountGateway {
    private final PromoterAccountMapper mapper;

    public MyBatisPromoterAccountGateway(PromoterAccountMapper mapper) {
        this.mapper = mapper;
    }

    private static AccountFilter criteria(SearchFilter filter) {
        Integer enabled = filter.enabled() == null ? null : (filter.enabled() ? 1 : 0);
        return new AccountFilter(filter.keyword(), filter.phone(), enabled);
    }

    private static PromoterAccount account(AccountRow row) {
        return new PromoterAccount(row.id(), row.displayName(), row.enabled() != 0, row.phone(), row.lastLoginAt());
    }

    @Override
    public long countAccounts(SearchFilter filter) {
        return mapper.countAccounts(criteria(filter));
    }

    @Override
    public List<PromoterAccount> accounts(SearchFilter filter, int limit, long offset) {
        return mapper.accounts(criteria(filter), limit, offset).stream()
                .map(MyBatisPromoterAccountGateway::account).toList();
    }

    @Override
    public Optional<PromoterAccount> lock(String id) {
        return mapper.lock(id).map(MyBatisPromoterAccountGateway::account);
    }

    @Override
    public void update(PromoterAccount account) {
        int changed = mapper.update(new AccountRow(account.id(), account.name(), account.enabled() ? 1 : 0,
                account.phone(), account.lastLoginAt()));
        if (changed != 1) throw new IllegalStateException("Locked promoter account update failed");
    }

    @Override
    public boolean exists(String id) {
        return mapper.exists(id);
    }

    @Override
    public long countActivities(PerformanceFilter filter) {
        return mapper.countActivities(filter);
    }

    @Override
    public List<Activity> activities(PerformanceFilter filter, int limit, long offset) {
        return mapper.activities(filter, limit, offset);
    }
}
