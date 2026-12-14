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

    public ProvisioningService(ChannelGateway channels, WechatGateway wechat, Telemetry telemetry) {
        this.channels = channels;
        this.wechat = wechat;
        this.telemetry = telemetry;
    }

    String provision(Channel channel) {
        String key = channel.key();
        String staff = channel.staffId();
        if (Channel.READY.equals(channel.status())) {
            // A read failure never authorizes a second add_contact_way.
            return wechat.confirmedContact(key, staff, channel.configId()).qrUrl();
        }
        if (!Channel.CREATING.equals(channel.status())) throw Channel.changed();
        telemetry.log("claim.provisioning", "INFO", key, "industry=" + channel.industryCode());
        WechatGateway.Contact remote = null;
        String pinned = null;
        try {
            remote = wechat.createContact(key, staff);
            if (remote.qrUrl() == null) {
                // Commit the provider ID before lookup, even if the process stops during the call.
                if (!channels.pinConfig(key, remote.configId())) throw Channel.changed();
                pinned = remote.configId();
                remote = wechat.confirmedContact(key, staff, pinned);
            }
        } catch (Problem failure) {
            String state = remote == null && failure instanceof WechatGateway.SafeRetry ? Channel.RETRY : Channel.UNKNOWN;
            boolean changed = channels.recordFailure(key, remote == null ? null : remote.configId(), state);
            telemetry.log("claim_provider_error", "ERROR", key, changed ? "state=" + state : "state=changed");
            throw failure;
        }
        if (!channels.markReady(key, Channel.CREATING, pinned, remote.configId())) throw Channel.changed();
        return remote.qrUrl();
    }

    public void recover(String key, String configId) {
        var channel = channels.find(key).orElseThrow(() -> new Problem(404, "没有该渠道签发记录。"));
        String candidate = channel.recoveryId(configId);
        if (Channel.READY.equals(channel.status())) return;
        var verified = wechat.confirmedContact(key, channel.staffId(), candidate);
        if (!channels.markReady(key, channel.status(), channel.configId(), verified.configId())) throw Channel.changed();
        telemetry.log("claim.reconciled", "INFO", key, "platform=wecom action=confirmed-existing-channel");
    }
}
