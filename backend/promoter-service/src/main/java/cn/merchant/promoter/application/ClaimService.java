package cn.merchant.promoter.application;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Industry;
import cn.merchant.promoter.domain.Problem;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.ChannelGateway;
import cn.merchant.promoter.domain.gateway.IndustryGateway;
import cn.merchant.promoter.domain.gateway.PromoterGateway;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ClaimService {
    public record Claim(String channelKey, String industryCode, String staffId, String groupId, String qrUrl) {
        @JsonProperty("demo") public boolean demo() { return false; }
    }

    private final PromoterGateway promoters;
    private final IndustryGateway industries;
    private final ChannelGateway channels;
    private final IndustryService catalog;
    private final ProvisioningService provisioning;
    private final TransactionTemplate transaction;

    public ClaimService(PromoterGateway promoters, IndustryGateway industries, ChannelGateway channels,
                        IndustryService catalog, ProvisioningService provisioning, TransactionTemplate template) {
        this.promoters = promoters;
        this.industries = industries;
        this.channels = channels;
        this.catalog = catalog;
        this.provisioning = provisioning;
        this.transaction = new TransactionTemplate(template.getTransactionManager());
        this.transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    public Claim claim(String id, String code, String request, Integer expectedVersion) {
        if (code == null || request == null || !code.matches("[A-Za-z0-9_-]{1,32}") || !request.matches("[A-Za-z0-9_-]{1,96}"))
            throw new Problem(400, "行业或领取凭据无效。");
        catalog.requireVisible(code);
        // Keep remote calls outside the reservation transaction and its row locks.
        Channel channel = transaction.execute(tx -> allocate(id, code, request, expectedVersion));
        String url = provisioning.provision(channel);
        return new Claim(channel.key(), channel.industryCode(), channel.staffId(), channel.groupId(), url);
    }

    private Channel allocate(String id, String code, String request, Integer expectedVersion) {
        // Shared lock order: promoter, industry, channel. Disable and version checks use the locked records.
        if (!promoters.lockActive(id)) throw new Problem(403, "当前地推账号不可用。");
        Industry industry = industries.lock(code).orElseThrow(Industry::unavailable);
        industry.requireClaimable(expectedVersion);
        var prior = channels.lockClaim(id, request);
        if (prior.isPresent()) {
            prior.get().requireRequest(code, expectedVersion);
            return resume(prior.get());
        }

        String staff = industry.nextStaff();
        industries.advance(code);
        var cached = channels.lockReusable(id, code, staff, industry.groupId(), industry.version());
        Channel channel;
        if (cached.isPresent()) {
            channel = resume(cached.get());
        } else {
            channel = Channel.reserve(code, staff, industry);
            Welcome snapshot = industries.staffOverride(code, staff)
                    .or(() -> industries.staffDefault(staff))
                    .map(rule -> rule.apply(industry.welcome())).orElse(industry.welcome());
            channels.insert(channel, id, request, snapshot, industry.promotionId());
        }
        channels.registerClaim(id, request, channel.key());
        return channel;
    }

    private Channel resume(Channel saved) {
        var next = saved.resume();
        if (Channel.RETRY.equals(saved.status()) && !channels.restart(saved.key())) throw Channel.changed();
        return next;
    }
}
