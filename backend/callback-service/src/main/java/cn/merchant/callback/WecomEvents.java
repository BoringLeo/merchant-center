package cn.merchant.callback;

import cn.merchant.common.Telemetry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
class WecomEvents {
    private final CallbackSettings config;
    private final Attribution stats;
    private final WecomClient client;
    private final JdbcTemplate db;
    private final Telemetry log;
    private final Baseline baseline;
    private final MerchantProfiles profiles;

    WecomEvents(CallbackSettings config, Attribution stats, WecomClient client, JdbcTemplate db, Telemetry log,
                Baseline baseline, MerchantProfiles profiles) {
        this.config = config;
        this.stats = stats;
        this.client = client;
        this.db = db;
        this.log = log;
        this.baseline = baseline;
        this.profiles = profiles;
    }

    // A named outcome preserves the reason for business exclusions separately from transport acknowledgement.
    String contact(String eventKey, Instant received, Map<String,String> fields) {
        String change = fields.getOrDefault("ChangeType", "");
        boolean formal = "add_external_contact".equals(change);
        if (!formal && !"add_half_external_contact".equals(change)) return "IGNORED";
        String external = fields.get("ExternalUserID");
        if (external == null || external.isBlank()) throw new IllegalArgumentException("Missing customer");
        var channel = stats.channel(fields.get("State"));
        if (channel.isEmpty() || !channel.get().staff().equals(fields.get("UserID"))) {
            log.log("callback.unattributed", "WARN", shortId(eventKey), "渠道或接待员工未匹配，留作异常记录");
            return "UNATTRIBUTED";
        }
        // An event can arrive before the allocating transaction confirms the remote QR code.
        if (!channel.get().ready()) {
            log.log("callback.channel_pending", "WARN", channel.get().key(), "渠道尚未确认签发，等待核对后重试");
            throw new IllegalStateException("Channel provisioning not confirmed");
        }
        Instant occurred = Instant.ofEpochSecond(Long.parseLong(fields.get("CreateTime")));
        var start = baseline.frozenAt();
        if (start.isEmpty() || !baseline.covers(channel.get().staff(), channel.get().groupId())) {
            log.log("callback.outside_pilot", "WARN", channel.get().key(), "渠道未进入已冻结的试点基线");
            return "OUTSIDE_SCOPE";
        }
        String merchant = merchant(external);
        if (!occurred.isAfter(start.get()) || baseline.existingFriend(merchant)) {
            log.log("callback.existing", "INFO", channel.get().key(), "切换前或已存在的客户关系");
            return "EXISTING";
        }
        boolean added = formal && stats.friend(merchant, channel.get(), occurred);
        try {
            String code = fields.get("WelcomeCode");
            if (code == null || code.isBlank()) {
                log.log("welcome.no_code", "INFO", channel.get().key(), "本次事件无欢迎凭据");
            } else {
                sendWelcomeOnce(eventKey, received, occurred, code, channel.get());
            }
            return "DONE";
        } finally {
            // The welcome is time-sensitive. Only enrich a newly attributed customer after its attempt.
            if (added) profiles.enqueue(merchant, external);
        }
    }

    private void sendWelcomeOnce(String eventKey, Instant received, Instant created, String code,
                                 Attribution.Channel channel) {
        String key = Keys.hash("welcome", config.corp, code);
        try {
            db.update("""
                INSERT INTO mc_cb_welcome(welcome_key,event_key,status,recorded_at)
                VALUES(?,?,'SENDING',?)
                """, key, eventKey, Timestamp.from(Instant.now()));
        } catch (DuplicateKeyException alreadyAttempted) {
            return;
        }
        String outcome;
        String image = channel.welcomeImage();
        if (channel.hasGroup() && (image == null || image.isBlank())) image = config.groupImages.get(channel.groupId());
        Instant now = Instant.now();
        // A disabled rule freezes two empty strings. Legacy NULL snapshots still inherit the default.
        if ("".equals(channel.text()) && "".equals(channel.welcomeImage())) {
            outcome = "DISABLED";
        } else if (now.isAfter(received.plusSeconds(19)) || now.isAfter(created.plusSeconds(20))) {
            outcome = "EXPIRED";
        } else if (channel.text() == null || channel.text().isBlank()
                || (channel.hasGroup() && (image == null || image.isBlank()))) {
            outcome = "MISSING_MATERIAL";
        } else {
            try {
                if (channel.hasGroup()) client.sendWelcome(code, channel.text(), image);
                else client.sendTextWelcome(code, channel.text());
                outcome = "SENT";
            } catch (WecomClient.ApiFailure failure) {
                outcome = failure.uncertain() ? "UNCERTAIN" : "REJECTED";
                String reason = failure.errorCode() == null ? "调用失败" : "企微返回 " + failure.errorCode();
                log.log("welcome.api_error", "WARN", channel.key(), reason);
            }
        }
        db.update("UPDATE mc_cb_welcome SET status=? WHERE welcome_key=?", outcome, key);
        if ("DISABLED".equals(outcome)) {
            log.log("welcome.disabled", "INFO", channel.key(), "签发时已关闭自动欢迎");
            return;
        }
        log.log("welcome." + outcome.toLowerCase(java.util.Locale.ROOT), "SENT".equals(outcome) ? "INFO" : "WARN",
                channel.key(), "SENT".equals(outcome) ? "企微已受理行业欢迎内容" : "请运营核对触达结果");
    }

    String group(String eventKey, String groupId) {
        if (!stats.trackedGroup(groupId)) return "IGNORED";
        var start = baseline.frozenAt();
        if (start.isEmpty() || !baseline.coversGroup(groupId)) {
            log.log("callback.outside_pilot", "WARN", shortId(eventKey), "目标群不在已冻结的试点基线内");
            return "OUTSIDE_SCOPE";
        }
        var waiting = stats.awaitingGroup(groupId);
        if (waiting.isEmpty()) return "DONE";
        int added = 0;
        for (var member : client.members(groupId)) {
            if (member.joinedEpoch() <= start.get().getEpochSecond()) continue;
            String merchant = merchant(member.userId());
            if (waiting.contains(merchant) && !baseline.existingMember(merchant, groupId) && stats.joined(merchant, groupId,
                    Instant.ofEpochSecond(member.joinedEpoch()))) added++;
        }
        log.log("group.reconciled", "INFO", shortId(eventKey), "核对群成员，新增归属 " + added);
        return "DONE";
    }

    private String merchant(String id) { return Keys.hash("wecom-merchant", config.corp, id); }
    private String shortId(String value) { return value.substring(0, 12); }
}
