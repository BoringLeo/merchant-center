package cn.merchant.callback;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

/** Immutable snapshot for the explicitly selected pilot staff and groups in one enterprise. */
@Service
@Profile({"production","local"})
@DependsOn("callbackSchema")
class Baseline {
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final WecomClient wecom;
    private final Environment env;
    private final String corp;
    private final String corpKey;

    Baseline(JdbcTemplate db, PlatformTransactionManager manager, WecomClient wecom, Environment env) {
        this.db = db;
        this.transaction = new TransactionTemplate(manager);
        this.wecom = wecom;
        this.env = env;
        this.corp = env.getRequiredProperty("WECOM_CORP_ID");
        if (corp.isBlank()) throw new IllegalArgumentException("WECOM_CORP_ID is required");
        this.corpKey = Keys.hash("baseline-enterprise", corp);
    }

    Optional<Instant> frozenAt() {
        return db.query("SELECT frozen_at FROM mc_baseline WHERE corp_key=? AND frozen_at IS NOT NULL",
                (r, n) -> r.getTimestamp(1).toInstant(), corpKey).stream().findFirst();
    }

    boolean existingFriend(String merchantKey) {
        return present("SELECT COUNT(*) FROM mc_baseline_friend WHERE corp_key=? AND merchant_key=?", corpKey, merchantKey);
    }

    boolean existingMember(String merchantKey, String group) {
        return present("SELECT COUNT(*) FROM mc_baseline_member WHERE corp_key=? AND group_key=? AND merchant_key=?",
                corpKey, scopeKey("GROUP", group), merchantKey);
    }

    boolean covers(String staff, String group) {
        if (staff == null || staff.isBlank() || group == null) return false;
        if (group.isEmpty()) return present("""
                SELECT COUNT(*) FROM mc_baseline_scope WHERE corp_key=? AND kind='STAFF' AND scope_key=?
                """, corpKey, scopeKey("STAFF", staff));
        return present("""
                SELECT COUNT(*) FROM mc_baseline_scope s JOIN mc_baseline_scope g ON s.corp_key=g.corp_key
                WHERE s.corp_key=? AND s.kind='STAFF' AND s.scope_key=? AND g.kind='GROUP' AND g.scope_key=?
                """, corpKey, scopeKey("STAFF", staff), scopeKey("GROUP", group));
    }

    boolean coversGroup(String group) {
        return group != null && present("SELECT COUNT(*) FROM mc_baseline_scope WHERE corp_key=? AND kind='GROUP' AND scope_key=?",
                corpKey, scopeKey("GROUP", group));
    }

    record Capture(Instant frozenAt, boolean created) {}

    Capture freeze() {
        Set<String> staff = identifiers(env.getProperty("WECOM_BASELINE_STAFF"));
        // Only an explicit empty list opts in to a staff-only baseline. A missing setting still fails closed.
        String configuredGroups = env.getProperty("WECOM_BASELINE_GROUPS");
        Set<String> groups = "".equals(configuredGroups) ? Set.of() : identifiers(configuredGroups);
        String fingerprint = Keys.hash("baseline-scope", String.join(",", staff), String.join(",", groups));
        return transaction.execute(status -> {
            // Check the same connection that will commit the immutable baseline, before writing or calling WeCom.
            String expected = env.getProperty("WECOM_PILOT_DATABASE", "");
            if (!expected.matches("[a-zA-Z0-9_]{1,64}") || expected.toLowerCase(Locale.ROOT).contains("demo")
                    || !expected.equals(mysqlCatalog())) {
                throw new IllegalStateException("请核对 WECOM_PILOT_DATABASE，存量采集仅允许使用指定的独立 MySQL 试点库。");
            }
            if (present("SELECT COUNT(*) FROM mc_promoter WHERE open_id LIKE 'demo-open-%'")
                    || present("SELECT COUNT(*) FROM mc_channel WHERE remote_config_id LIKE 'demo-%' OR qr_url LIKE '/demo/%'")) {
                throw new IllegalStateException("检测到演示数据，未采集存量。请使用独立试点库。");
            }
            return capture(staff, groups, fingerprint);
        });
    }

    String mysqlCatalog() {
        return db.execute((ConnectionCallback<String>) connection ->
                "MySQL".equals(connection.getMetaData().getDatabaseProductName()) ? connection.getCatalog() : null);
    }

    private record Header(String scope, Timestamp frozen) {}

    private Capture capture(Set<String> staff, Set<String> groups, String fingerprint) {
        // The unique row serializes competing collectors. Nothing is visible until all remote reads,
        // comparison data and the end-of-capture timestamp commit together. A crash rolls back the lock and rows.
        db.update("""
                INSERT INTO mc_baseline(corp_key,scope_hash,started_at) VALUES(?,?,?)
                ON DUPLICATE KEY UPDATE corp_key=mc_baseline.corp_key
                """, corpKey, fingerprint, Timestamp.from(Instant.now()));
        Header header = db.queryForObject("SELECT scope_hash,frozen_at FROM mc_baseline WHERE corp_key=? FOR UPDATE",
                (r, n) -> new Header(r.getString(1), r.getTimestamp(2)), corpKey);
        if (!fingerprint.equals(header.scope())) {
            throw new IllegalStateException("Baseline already frozen for a different pilot scope");
        }
        validateScope(staff, groups);
        if (header.frozen() != null) return new Capture(header.frozen().toInstant(), false);

        Set<String> friends = new HashSet<>();
        for (String person : staff) {
            addScope("STAFF", person);
            for (String external : wecom.customers(person)) friends.add(merchantKey(external));
        }
        db.batchUpdate("INSERT INTO mc_baseline_friend(corp_key,merchant_key) VALUES(?,?)", friends, 500, (ps, key) -> {
            ps.setString(1, corpKey);
            ps.setString(2, key);
        });
        for (String group : groups) {
            String groupKey = addScope("GROUP", group);
            Set<String> members = new HashSet<>();
            for (var member : wecom.members(group)) members.add(merchantKey(member.userId()));
            db.batchUpdate("INSERT INTO mc_baseline_member(corp_key,group_key,merchant_key) VALUES(?,?,?)",
                    members, 500, (ps, key) -> {
                        ps.setString(1, corpKey);
                        ps.setString(2, groupKey);
                        ps.setString(3, key);
                    });
        }
        Instant completed = Instant.now().truncatedTo(ChronoUnit.MICROS);
        db.update("UPDATE mc_baseline SET frozen_at=? WHERE corp_key=?", Timestamp.from(completed), corpKey);
        return new Capture(completed, true);
    }

    private void validateScope(Set<String> requestedStaff, Set<String> requestedGroups) {
        Set<String> matchedStaff = new HashSet<>();
        Set<String> matchedGroups = new HashSet<>();
        db.query("SELECT staff_ids,group_id FROM mc_industry WHERE enabled=1 ORDER BY code FOR UPDATE", row -> {
            String group = row.getString(2);
            if (!group.isEmpty() && !requestedGroups.contains(group)) return;
            for (String person : row.getString(1).split(",")) {
                if (requestedStaff.contains(person.trim())) {
                    matchedStaff.add(person.trim());
                    if (!group.isEmpty()) matchedGroups.add(group);
                }
            }
        });
        if (!matchedStaff.equals(requestedStaff) || !matchedGroups.equals(requestedGroups)) {
            throw new IllegalArgumentException("Selected staff and groups must belong to enabled pilot industries together");
        }
    }

    private String addScope(String kind, String raw) {
        String key = scopeKey(kind, raw);
        db.update("INSERT INTO mc_baseline_scope(corp_key,kind,scope_key) VALUES(?,?,?)", corpKey, kind, key);
        return key;
    }

    private static Set<String> identifiers(String csv) {
        if (csv == null || csv.isBlank()) throw new IllegalArgumentException("Explicit pilot staff and groups are required");
        Set<String> ids = new TreeSet<>();
        for (String item : csv.split(",", -1)) {
            String id = item.trim();
            if (id.isEmpty()) throw new IllegalArgumentException("Empty identifier in pilot scope");
            ids.add(id);
        }
        return ids;
    }

    private String scopeKey(String kind, String id) { return Keys.hash("baseline-scope-id", corp, kind, id); }
    private String merchantKey(String id) { return Keys.hash("wecom-merchant", corp, id); }
    private boolean present(String sql, Object... args) { return db.queryForObject(sql, Long.class, args) > 0; }
}

@Component
@Profile("production")
@ConditionalOnProperty(name="merchant.baseline.run", havingValue="true")
class BaselineRunner implements ApplicationRunner {
    private final Baseline baseline;
    private final Environment env;
    private final ConfigurableApplicationContext context;

    BaselineRunner(Baseline baseline, Environment env, ConfigurableApplicationContext context) {
        this.baseline = baseline;
        this.env = env;
        this.context = context;
    }

    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext ||
                !"none".equalsIgnoreCase(env.getProperty("spring.main.web-application-type", ""))) {
            throw new IllegalStateException("Run the baseline collector as a standalone non-web process");
        }
        if (env.getProperty("merchant.prepare-group-qr", Boolean.class, false))
            throw new IllegalStateException("Run the baseline capture and group provisioning separately");
        var result = baseline.freeze();
        LoggerFactory.getLogger(BaselineRunner.class).info("baseline created={} frozenAt={}", result.created(), result.frozenAt());
        context.close();
    }
}
