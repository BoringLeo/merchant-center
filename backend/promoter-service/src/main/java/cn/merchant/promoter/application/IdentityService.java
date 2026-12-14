package cn.merchant.promoter.application;

import cn.merchant.promoter.domain.Problem;
import cn.merchant.promoter.domain.Promoter;
import cn.merchant.promoter.domain.gateway.PromoterGateway;
import cn.merchant.promoter.domain.gateway.WechatGateway;
import cn.merchant.promoter.domain.gateway.WechatGateway.Identity;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class IdentityService {
    public record Person(String id, String displayName) {}
    public record Login(Person person, String avatarUrl) {}

    private final PromoterGateway promoters;
    private final WechatGateway wechat;
    private final TransactionTemplate transaction;

    public IdentityService(PromoterGateway promoters, WechatGateway wechat, TransactionTemplate template) {
        this.promoters = promoters;
        this.wechat = wechat;
        this.transaction = new TransactionTemplate(template.getTransactionManager());
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public Person active(String id) {
        if (id == null) throw new Problem(401, "请先登录。");
        var user = promoters.find(id).orElseThrow(() -> new Problem(401, "请重新登录。"));
        user.requireActive();
        return new Person(user.id(), user.name());
    }

    public String authorizeUrl(String state) {
        return wechat.authorizeUrl(state);
    }

    public Login login(String code) {
        if (code.isBlank() || code.length() > 256) throw new Problem(403, "未取得有效授权，请从首页重新登录。");
        var identity = wechat.exchange(code);
        var person = bind(identity);
        promoters.recordLogin(person.id());
        return new Login(person, identity.avatarUrl());
    }

    public Person bind(Identity identity) {
        Promoter.rejectReserved(identity.openId());
        String appId = wechat.appId();
        if (appId.getBytes(StandardCharsets.UTF_8).length > 128) throw new Problem(503, "公众号 AppID 配置异常。");
        // Concurrent first logins may collide on either unique index. Re-read after rollback.
        for (int attempt = 0; ; attempt++) {
            try {
                return transaction.execute(status -> bindLocked(appId, identity));
            } catch (PromoterGateway.BindingCollision duplicate) {
                if (attempt > 0) throw Promoter.bindingConflict();
            }
        }
    }

    private Person bindLocked(String appId, Identity identity) {
        var promoter = promoters.lockByUnionId(identity.unionId());
        Person person;
        if (promoter.isPresent()) {
            var user = promoter.get();
            user.requireIdentity(identity.unionId());
            person = new Person(user.id(), user.name());
        } else {
            // Only the first grant seeds the display name. Later edits belong to the operator.
            person = new Person("p-" + UUID.randomUUID().toString().replace("-", ""), identity.displayName());
            promoters.register(person.id(), identity.unionId(), person.displayName());
        }
        // OpenID is a scoped conflict check. Only UnionID selects the account.
        String openId = identity.openId();
        var owner = promoters.lockBinding(appId, openId);
        if (owner.isPresent()) {
            if (!person.id().equals(owner.get())) throw Promoter.bindingConflict();
        } else {
            if (promoters.hasUnverifiedLegacyOwner(person.id(), openId))
                throw new Problem(409, "历史微信账号待核对，请联系管理员。");
            promoters.bind(appId, openId, person.id());
        }
        return person;
    }
}
