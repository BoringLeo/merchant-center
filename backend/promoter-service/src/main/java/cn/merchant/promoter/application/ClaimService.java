package cn.merchant.promoter.application;

import cn.merchant.promoter.application.IndustryService.Plan;
import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.ClaimContext.Configuration;
import cn.merchant.promoter.domain.Problem;
import cn.merchant.promoter.domain.gateway.ChannelGateway;
import cn.merchant.promoter.domain.gateway.IndustryGateway;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import org.springframework.stereotype.Service;

@Service
public class ClaimService {
    public record Claim(String channelKey, String industryCode, String staffId, int staffCount, String groupId, String qrUrl) {
        @JsonProperty("demo") public boolean demo() { return false; }
    }

    private record Issued(Claim claim, String request) {}

    private final IndustryGateway industries;
    private final ChannelGateway channels;
    private final IndustryService catalog;
    private final ProvisioningService provisioning;
    private final ClaimCache<Configuration, Plan> plans = new ClaimCache<>(256, Duration.ofMinutes(1));
    private final ClaimCache<String, Issued> codes = new ClaimCache<>(10000, Duration.ofMinutes(5));

    public ClaimService(IndustryGateway industries, ChannelGateway channels, IndustryService catalog,
                        ProvisioningService provisioning) {
        this.industries = industries;
        this.channels = channels;
        this.catalog = catalog;
        this.provisioning = provisioning;
    }

    public Claim claim(String id, String code, String request, Integer expectedVersion) {
        if (id == null) throw new Problem(401, "请先登录。");
        if (code == null || request == null || !code.matches("[A-Za-z0-9_-]{1,32}") || !request.matches("[A-Za-z0-9_-]{1,96}"))
            throw new Problem(400, "行业或领取凭据无效。");
        catalog.requireVisible(code);
        var context = industries.context(id, code, request, expectedVersion);
        var config = context.configuration();
        String state = context.state();
        if (context.previousKey() != null && !state.equals(context.previousKey())) {
            // A pre-migration request may refer to an opaque, still valid channel.
            var prior = channels.find(context.previousKey()).orElseThrow(Channel::changed);
            prior.requireRequest(code, config.version(), config.staff());
            return codes.get(prior.key(), () -> issue(resume(prior), id, request, true)).claim();
        }

        var result = codes.get(state, () -> {
            Channel channel = allocate(state, config, id, request);
            return issue(channel, id, request, context.previousKey() != null);
        });
        // Separate request receipts are only needed for a new request key.
        if (context.previousKey() == null && !request.equals(result.request()))
            channels.registerClaim(id, request, state);
        return result.claim();
    }

    private Issued issue(Channel channel, String id, String request, boolean recorded) {
        String url = provisioning.provision(channel);
        if (!recorded) channels.registerClaim(id, request, channel.key());
        return new Issued(new Claim(channel.key(), channel.industryCode(), channel.staffId(),
                channel.staffIds().size(), channel.groupId(), url), request);
    }

    private Channel allocate(String state, Configuration config, String id, String request) {
        var saved = channels.find(state);
        if (saved.isEmpty()) {
            var plan = plans.get(config, () -> catalog.plan(config));
            var channel = new Channel(state, config.code(), config.staff(), plan.industry().groupId(),
                    config.version(), Channel.CREATING, null);
            if (channels.reserve(channel, id, request, plan.snapshots(), plan.industry().promotionId())) return channel;
            saved = channels.find(state);
        }
        var existing = saved.orElseThrow(() -> new Problem(409, "领码凭据已过期，请重新领码。", "CLAIM_EXPIRED"));
        existing.requireRequest(config.code(), config.version(), config.staff());
        return resume(existing);
    }

    private Channel resume(Channel saved) {
        var next = saved.resume();
        if (Channel.RETRY.equals(saved.status()) && !channels.restart(saved.key())) throw Channel.changed();
        return next;
    }
}
