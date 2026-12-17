package cn.merchant.callback.application;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.ContactChange;
import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.gateway.CallbackCodec;
import cn.merchant.callback.domain.gateway.InboxGateway;
import cn.merchant.callback.domain.gateway.WecomGateway;
import cn.merchant.common.Telemetry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class WecomEvents {
    private final CallbackCodec config;
    private final Attribution stats;
    private final WecomGateway client;
    private final InboxGateway inbox;
    private final Telemetry log;
    private final Baseline baseline;
    private final MerchantProfiles profiles;

    public WecomEvents(CallbackCodec config, Attribution stats, WecomGateway client, InboxGateway inbox, Telemetry log,
                Baseline baseline, MerchantProfiles profiles) {
        this.config = config;
        this.stats = stats;
        this.client = client;
        this.inbox = inbox;
        this.log = log;
        this.baseline = baseline;
        this.profiles = profiles;
    }

    // A named outcome preserves the reason for business exclusions separately from transport acknowledgement.
    public String contact(String eventKey, Instant received, Map<String,String> fields) {
        String change = fields.getOrDefault("ChangeType", "");
        ContactChange relation = ContactChange.from(change);
        boolean formal = relation == ContactChange.ACTIVE;
        if (relation == null && !"add_half_external_contact".equals(change)) return "IGNORED";
        String external = fields.get("ExternalUserID");
        String staff = fields.get("UserID");
        if (external == null || external.isBlank() || staff == null || staff.isBlank() || staff.length() > 64) {
            throw new IllegalArgumentException("Missing customer or staff");
        }
        Instant occurred = Instant.ofEpochSecond(Long.parseLong(fields.get("CreateTime")));
        String merchant = merchant(external);
        var start = baseline.frozenAt();
        // 删除和重加可能没有 State，不依赖原二维码反查员工，更不能删除首次业绩。
        if (relation == ContactChange.CUSTOMER_DELETED || relation == ContactChange.STAFF_DELETED) {
            if (start.isEmpty() || !baseline.covers(staff, "")) return "OUTSIDE_SCOPE";
            if (!occurred.isAfter(start.get()) || baseline.existingFriend(merchant)) return "EXISTING";
            stats.removeContact(merchant, staff, relation, occurred);
            log.log("contact." + change, "INFO", shortId(eventKey), "已核对客户与客服的删除事件");
            return "DONE";
        }
        String state = fields.get("State");
        Channel channel = stats.channel(state, staff).orElse(null);
        // An event can arrive before the allocating transaction confirms the remote QR code.
        if (channel != null && !channel.ready()) {
            log.log("callback.channel_pending", "WARN", channel.key(), "渠道尚未确认签发，等待核对后重试");
            throw new IllegalStateException("Channel provisioning not confirmed");
        }
        if (channel == null || !channel.staff().equals(staff)) {
            if (formal && (state == null || state.isBlank()) && start.isPresent()
                    && occurred.isAfter(start.get()) && baseline.covers(staff, "")
                    && stats.restoreContact(merchant, staff, occurred)) return "DONE";
            log.log("callback.unattributed", "WARN", shortId(eventKey), "渠道或接待员工未匹配，留作异常记录");
            return "UNATTRIBUTED";
        }
        if (start.isEmpty() || !baseline.covers(channel.staff(), channel.groupId())) {
            log.log("callback.outside_pilot", "WARN", channel.key(), "渠道未进入已冻结的试点基线");
            return "OUTSIDE_SCOPE";
        }
        if (!occurred.isAfter(start.get()) || baseline.existingFriend(merchant)) {
            log.log("callback.existing", "INFO", channel.key(), "切换前或已存在的客户关系");
            return "EXISTING";
        }
        boolean added = formal && stats.friend(merchant, channel, occurred);
        try {
            if (stats.wasDeleted(merchant, staff, occurred)) return "DONE";
            if (channel.hasGroup() && stats.dismissed(channel.groupId())) {
                log.log("welcome.dismissed", "WARN", channel.key(), "目标群已解散，未发送失效群码");
                return "DONE";
            }
            String code = fields.get("WelcomeCode");
            if (code == null || code.isBlank()) {
                log.log("welcome.no_code", "INFO", channel.key(), "本次事件无欢迎凭据");
            } else {
                sendWelcomeOnce(eventKey, received, occurred, code, channel);
            }
            return "DONE";
        } finally {
            // The welcome is time-sensitive. Only enrich a newly attributed customer after its attempt.
            if (added) profiles.enqueue(merchant, external);
        }
    }

    private void sendWelcomeOnce(String eventKey, Instant received, Instant created, String code,
                                 Channel channel) {
        String key = Keys.hash("welcome", config.corp(), code);
        if (!inbox.reserveWelcome(key, eventKey, Instant.now())) return;
        String fallback = channel.hasGroup() ? config.groupImage(channel.groupId()) : null;
        Channel.Welcome plan = channel.planWelcome(received, created, Instant.now(), fallback);
        String outcome = plan.skipReason();
        if (outcome == null) {
            try {
                if (plan.image() != null) client.sendWelcome(code, plan.text(), plan.image());
                else client.sendTextWelcome(code, plan.text());
                outcome = "SENT";
            } catch (WecomGateway.ApiFailure failure) {
                outcome = failure.uncertain() ? "UNCERTAIN" : "REJECTED";
                String reason = failure.errorCode() == null ? "调用失败" : "企微返回 " + failure.errorCode();
                log.log("welcome.api_error", "WARN", channel.key(), reason);
            }
        }
        inbox.recordWelcome(key, outcome);
        if ("DISABLED".equals(outcome)) {
            log.log("welcome.disabled", "INFO", channel.key(), "签发时已关闭自动欢迎");
            return;
        }
        log.log("welcome." + outcome.toLowerCase(java.util.Locale.ROOT), "SENT".equals(outcome) ? "INFO" : "WARN",
                channel.key(), "SENT".equals(outcome) ? "企微已受理行业欢迎内容" : "请运营核对触达结果");
    }

    public String dismiss(String eventKey, String groupId, String time) {
        if (!stats.trackedGroup(groupId)) return "IGNORED";
        if (baseline.frozenAt().isEmpty() || !baseline.coversGroup(groupId)) return "OUTSIDE_SCOPE";
        stats.dismiss(groupId, Instant.ofEpochSecond(Long.parseLong(time)));
        log.log("group.dismissed", "INFO", shortId(eventKey), "客户群已解散，保留历史入群记录");
        return "DONE";
    }

    public String group(String eventKey, String groupId) {
        if (!stats.trackedGroup(groupId) || stats.dismissed(groupId)) return "IGNORED";
        var start = baseline.frozenAt();
        if (start.isEmpty() || !baseline.coversGroup(groupId)) {
            log.log("callback.outside_pilot", "WARN", shortId(eventKey), "目标群不在已冻结的试点基线内");
            return "OUTSIDE_SCOPE";
        }
        // 即使已无人等待入群，群变更也可能表示已归属的商家退出、被移出或重新入群。
        var watched = stats.watchedMembers(groupId);
        var current = new HashSet<String>();
        var candidates = new HashMap<String, Instant>();
        Instant requestedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        for (var member : client.members(groupId)) {
            String merchant = merchant(member.userId());
            current.add(merchant);
            Instant previous = watched.get(merchant);
            Instant joined = Instant.ofEpochSecond(member.joinedEpoch());
            if (previous == null || !joined.isAfter(previous) || !joined.isAfter(start.get())
                    || baseline.existingMember(merchant, groupId)) continue;
            candidates.put(merchant, joined);
        }
        int added = stats.reconcile(groupId, requestedAt, current, candidates);
        log.log("group.reconciled", "INFO", shortId(eventKey), "核对群成员，新增归属 " + added);
        return "DONE";
    }

    private String merchant(String id) { return Keys.hash("wecom-merchant", config.corp(), id); }
    private String shortId(String value) { return value.substring(0, 12); }
}
