package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.Promoter;
import cn.merchant.promoter.domain.gateway.PromoterGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.PromoterMapper;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisPromoterGateway implements PromoterGateway {
    private final PromoterMapper mapper;
    private volatile boolean loginColumnAvailable;

    public MyBatisPromoterGateway(PromoterMapper mapper) {
        this.mapper = mapper;
    }

    @Override public Optional<Promoter> find(String id) {
        return Optional.ofNullable(mapper.find(id));
    }

    @Override public Optional<Promoter> lockByUnionId(String unionId) {
        return Optional.ofNullable(mapper.lockByUnionId(unionId));
    }

    @Override public boolean lockActive(String id) {
        return Integer.valueOf(1).equals(mapper.lockEnabled(id));
    }

    @Override public void register(String id, String unionId, String name) {
        insert(() -> mapper.register(id, unionId, name));
    }

    @Override public Optional<String> lockBinding(String appId, String openId) {
        return Optional.ofNullable(mapper.lockBinding(bytes(appId), bytes(openId)));
    }

    @Override public boolean hasUnverifiedLegacyOwner(String id, String openId) {
        return mapper.legacyOwners(id, openId, bytes(openId)) > 0;
    }

    @Override public void bind(String appId, String openId, String id) {
        insert(() -> mapper.bind(bytes(appId), bytes(openId), id));
    }

    private void insert(Runnable action) {
        try {
            action.run();
        } catch (DuplicateKeyException duplicate) {
            throw new BindingCollision(duplicate);
        }
    }

    @Override public void recordLogin(String id) {
        if (!loginColumnAvailable) loginColumnAvailable = mapper.loginColumnCount() > 0;
        if (loginColumnAvailable) mapper.recordLogin(id);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
