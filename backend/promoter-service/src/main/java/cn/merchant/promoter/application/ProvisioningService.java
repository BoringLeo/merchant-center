package cn.merchant.promoter.application;

import cn.merchant.common.Telemetry;
import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Problem;
import cn.merchant.promoter.domain.gateway.ChannelGateway;
import cn.merchant.promoter.domain.gateway.WechatGateway;
import org.springframework.stereotype.Service;

@Service
public class ProvisioningService {
    private final ChannelGateway channels;
    private final WechatGateway wechat;
    private final Telemetry telemetry;
    private final ContactLimiter limiter;

    public ProvisioningService(ChannelGateway channels, WechatGateway wechat, Telemetry telemetry, ContactLimiter limiter) {
        this.limiter = limiter;
        this.channels = channels;
        this.wechat = wechat;
        this.telemetry = telemetry;
    }

    String provision(Channel channel) {
        String key = channel.key();
        var staff = channel.staffIds();
        if (Channel.READY.equals(channel.status())) {
            // A read failure never authorizes a second add_contact_way.
            return limiter.call(() -> wechat.confirmedContact(key, staff, channel.configId())).qrUrl();
        }
        if (!Channel.CREATING.equals(channel.status())) throw Channel.changed();
        WechatGateway.Contact remote = null;
        String pinned = null;
        try {
            remote = limiter.call(() -> wechat.createContact(key, staff));
            if (remote.qrUrl() == null) {
                // Commit the provider ID before lookup, even if the process stops during the call.
                if (!channels.pinConfig(key, remote.configId())) throw Channel.changed();
                String candidate = remote.configId();
                pinned = candidate;
                remote = limiter.call(() -> wechat.confirmedContact(key, staff, candidate));
            }
            if (!channels.markReady(key, Channel.CREATING, pinned, remote.configId())) throw Channel.changed();
            return remote.qrUrl();
        } catch (RuntimeException failure) {
            String state = remote == null && failure instanceof WechatGateway.SafeRetry ? Channel.RETRY : Channel.UNKNOWN;
            boolean changed = channels.recordFailure(key, remote == null ? null : remote.configId(), state);
            telemetry.log("claim_provider_error", "ERROR", key, changed ? "state=" + state : "state=changed");
            throw failure;
        }
    }

    public void recover(String key, String configId) {
        var channel = channels.find(key).orElseThrow(() -> new Problem(404, "没有该渠道签发记录。"));
        String candidate = channel.recoveryId(configId);
        if (Channel.READY.equals(channel.status())) return;
        var verified = limiter.call(() -> wechat.confirmedContact(key, channel.staffIds(), candidate));
        if (!channels.markReady(key, channel.status(), channel.configId(), verified.configId())) throw Channel.changed();
        telemetry.log("claim.reconciled", "INFO", key, "platform=wecom action=confirmed-existing-channel");
    }
}
