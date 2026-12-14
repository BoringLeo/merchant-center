package cn.merchant.promoter.domain.gateway;

import cn.merchant.promoter.domain.Promoter;
import java.util.Optional;

public interface PromoterGateway {
    final class BindingCollision extends RuntimeException {
        public BindingCollision(Throwable cause) { super("Concurrent promoter binding", cause); }
    }

    Optional<Promoter> find(String id);
    Optional<Promoter> lockByUnionId(String unionId);
    boolean lockActive(String id);
    void register(String id, String unionId, String name);
    Optional<String> lockBinding(String appId, String openId);
    boolean hasUnverifiedLegacyOwner(String id, String openId);
    void bind(String appId, String openId, String id);
    void recordLogin(String id);
}
