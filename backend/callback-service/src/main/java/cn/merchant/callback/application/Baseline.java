package cn.merchant.callback.application;

import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.PilotScope;
import cn.merchant.callback.domain.gateway.BaselineGateway;
import cn.merchant.callback.domain.gateway.PilotDatabase;
import cn.merchant.callback.domain.gateway.WecomGateway;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile({"production","local"})
@DependsOn("callbackSchema")
public class Baseline {
    private final BaselineGateway records;
    private final PilotDatabase database;
    private final TransactionTemplate transaction;
    private final WecomGateway wecom;
    private final Environment env;
    private final String corp;
    private final String corpKey;

    public Baseline(BaselineGateway records, PilotDatabase database, PlatformTransactionManager manager,
                    WecomGateway wecom, Environment env) {
        this.records = records;
        this.database = database;
        this.transaction = new TransactionTemplate(manager);
        this.wecom = wecom;
        this.env = env;
        this.corp = env.getRequiredProperty("WECOM_CORP_ID");
        if (corp.isBlank()) throw new IllegalArgumentException("WECOM_CORP_ID is required");
        this.corpKey = Keys.hash("baseline-enterprise", corp);
    }

    public Optional<Instant> frozenAt() { return records.frozenAt(corpKey); }
    public boolean existingFriend(String merchant) { return records.hasFriend(corpKey, merchant); }
    public boolean existingMember(String merchant, String group) {
        return records.hasMember(corpKey, scopeKey("GROUP", group), merchant);
    }

    public boolean covers(String staff, String group) {
        if (staff == null || staff.isBlank() || group == null) return false;
        return records.hasScope(corpKey, "STAFF", scopeKey("STAFF", staff)) && (group.isEmpty() || coversGroup(group));
    }

    public boolean coversGroup(String group) {
        return group != null && records.hasScope(corpKey, "GROUP", scopeKey("GROUP", group));
    }

    public record Capture(Instant frozenAt, boolean created) {}

    public Capture freeze() {
        PilotScope scope = PilotScope.parse(env.getProperty("WECOM_BASELINE_STAFF"), env.getProperty("WECOM_BASELINE_GROUPS"));
        return transaction.execute(status -> {
            String expected = env.getProperty("WECOM_PILOT_DATABASE", "");
            if (!expected.matches("[a-zA-Z0-9_]{1,64}") || expected.toLowerCase(Locale.ROOT).contains("demo")
                    || !expected.equals(database.mysqlCatalog(false))) {
                throw new IllegalStateException("请核对 WECOM_PILOT_DATABASE，存量采集仅允许使用指定的独立 MySQL 试点库。");
            }
            if (database.containsDemoData()) {
                throw new IllegalStateException("检测到演示数据，未采集存量。请使用独立试点库。");
            }
            return capture(scope);
        });
    }

    /** 离线采集以企业为单位互斥。任何一次读取或落库失败，都要回滚整份基线。 */
    private Capture capture(PilotScope scope) {
        String fingerprint = scope.fingerprint();
        var header = records.reserve(corpKey, fingerprint, Instant.now());
        if (!fingerprint.equals(header.scope())) {
            throw new IllegalStateException("Baseline already frozen for a different pilot scope");
        }
        scope.validate(records.lockAssignments());
        if (header.frozen() != null) return new Capture(header.frozen(), false);

        Set<String> friends = new HashSet<>();
        for (String person : scope.staff()) {
            addScope("STAFF", person);
            for (String external : wecom.customers(person)) friends.add(merchantKey(external));
        }
        records.addFriends(corpKey, friends);
        for (String group : scope.groups()) {
            String groupKey = addScope("GROUP", group);
            Set<String> members = new HashSet<>();
            for (var member : wecom.members(group)) members.add(merchantKey(member.userId()));
            records.addMembers(corpKey, groupKey, members);
        }
        Instant completed = Instant.now().truncatedTo(ChronoUnit.MICROS);
        records.freeze(corpKey, completed);
        return new Capture(completed, true);
    }

    private String addScope(String kind, String raw) {
        String key = scopeKey(kind, raw);
        records.addScope(corpKey, kind, key);
        return key;
    }

    private String scopeKey(String kind, String id) { return Keys.hash("baseline-scope-id", corp, kind, id); }
    private String merchantKey(String id) { return Keys.hash("wecom-merchant", corp, id); }
}
