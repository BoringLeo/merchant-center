package cn.merchant.promoter;

import cn.merchant.common.Telemetry;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import org.springframework.jdbc.BadSqlGrammarException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class PortalStore {
    record Person(String id, String displayName) {}
    record Industry(String code, String name, String pitch, int version) {}
    record Claim(String channelKey, String industryCode, String staffId, String groupId, String qrUrl) {
        @JsonProperty("demo") public boolean demo() { return false; }
    }
    private record Allocation(Claim claim, boolean create, String configId) {
        Allocation(Claim claim, boolean create) { this(claim,create,null); }
    }
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final WechatGateway wx;
    private final Telemetry telemetry;
    private final Set<String> pilotIndustries;
    PortalStore(JdbcTemplate db, TransactionTemplate transactionTemplate, WechatGateway wx, Telemetry telemetry,
                @Value("${PROMOTER_PILOT_INDUSTRIES:}") String pilotCodes) {
        this.db = db;
        this.tx = new TransactionTemplate(transactionTemplate.getTransactionManager());
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.wx = wx;
        this.telemetry = telemetry;
        this.pilotIndustries = pilotCodes.isBlank() ? Set.of() : Arrays.stream(pilotCodes.split(",", -1))
                .map(String::trim)
                .map(code -> {
                    if (!code.matches("[a-zA-Z0-9_-]{1,32}"))
                        throw new IllegalArgumentException("PROMOTER_PILOT_INDUSTRIES contains an invalid industry code");
                    return code.toUpperCase(Locale.ROOT);
                }).collect(Collectors.toUnmodifiableSet());
    }
    Person active(String id) {
        if (id == null) throw new Problem(401, "请先登录。");
        return db.query("SELECT id, display_name, enabled FROM mc_promoter WHERE id=?", (r,n) -> {
            if (r.getInt("enabled") != 1) throw new Problem(403, "当前地推账号已停用。");
            return new Person(r.getString("id"), r.getString("display_name"));
        }, id).stream().findFirst().orElseThrow(() -> new Problem(401, "请重新登录。"));
    }
    Person bind(WechatGateway.Identity user) {
        // A unique index resolves simultaneous first logins. Re-read in a new transaction after a race.
        for (int attempt=0; attempt<2; attempt++) {
            try {
                return tx.execute(status -> bindLocked(user));
            } catch (DuplicateKeyException duplicate) {
                if (attempt==1) throw new Problem(409,"微信身份绑定冲突，请联系管理员。");
            }
        }
        throw new IllegalStateException("Unreachable identity binding state");
    }
    private Person bindLocked(WechatGateway.Identity user) {
        if (reservedIdentity(user.openId())) throw new Problem(403,"该历史身份不可用于网页登录。");
        record Bound(String id,String unionId,String name,int enabled,String legacyOpenId) {}
        var existing=db.query("SELECT id,union_id,display_name,enabled,open_id FROM mc_promoter WHERE union_id=? FOR UPDATE",
                (r,n)->new Bound(r.getString(1),r.getString(2),r.getString(3),r.getInt(4),r.getString(5)),user.unionId())
                .stream().findFirst().orElse(null);
        if (existing!=null) {
            // Fail closed if an existing database uses a case-insensitive collation.
            if (!user.unionId().equals(existing.unionId())) throw new Problem(409,"微信身份绑定冲突，请联系管理员。");
            if (reservedIdentity(existing.legacyOpenId())) throw new Problem(403,"该历史身份不可用于网页登录。");
            if (existing.enabled()!=1) throw new Problem(403,"当前地推账号已停用。");
        }
        String id=existing==null ? "p-"+randomKey() : existing.id();
        if (existing==null)
            db.update("INSERT INTO mc_promoter(id,union_id,display_name,enabled) VALUES(?,?,?,1)",
                    id,user.unionId(),user.displayName());
        checkBinding(id,user.openId());
        // The WeChat nickname seeds a new account once. Operators own the saved account name.
        return new Person(id,existing==null ? user.displayName() : existing.name());
    }
    private static boolean reservedIdentity(String openId) {
        return openId!=null && (openId.startsWith("wecom-pilot:") || openId.startsWith("demo-open-"));
    }
    private void checkBinding(String promoterId,String openId) {
        // A scoped OpenID can reject a conflicting grant, never select the account to sign in.
        byte[] app=wx.property("WECHAT_APP_ID").getBytes(StandardCharsets.UTF_8);
        if (app.length>128) throw new Problem(503,"公众号 AppID 配置异常。");
        byte[] open=openId.getBytes(StandardCharsets.UTF_8);
        var owners=db.queryForList("SELECT promoter_id FROM mc_wechat_binding WHERE app_id=? AND open_id=? FOR UPDATE",
                String.class,app,open);
        if (!owners.isEmpty()) {
            if (!promoterId.equals(owners.get(0))) throw new Problem(409,"微信身份绑定冲突，请联系管理员。");
            return;
        }
        // Pre-upgrade OpenIDs lack an AppID. Never auto-link an unverified legacy account.
        if (db.queryForObject("""
                SELECT COUNT(*) FROM mc_promoter p WHERE p.open_id=? AND p.id<>?
                AND NOT EXISTS (SELECT 1 FROM mc_wechat_binding b WHERE b.promoter_id=p.id AND b.open_id=?)
                """,Integer.class,openId,promoterId,open)>0)
            throw new Problem(409,"历史微信账号待核对，请联系管理员。");
        db.update("INSERT INTO mc_wechat_binding(app_id,open_id,promoter_id) VALUES(?,?,?)",app,open,promoterId);
    }
    private boolean visible(String code) {
        return pilotIndustries.isEmpty() || pilotIndustries.contains(code.toUpperCase(Locale.ROOT));
    }
    private void requireVisible(String code) {
        if (!visible(code)) throw new Problem(404, "该行业当前不可用。");
    }
    private static final String ELIGIBLE = "i.enabled=1 AND NOT EXISTS " +
            "(SELECT 1 FROM mc_industry_deleted d WHERE d.industry_code=i.code)";
    private boolean hasPromotions() {
        // Keep existing installations readable while the promotion schema is migrated.
        return db.queryForObject("SELECT COUNT(*) FROM information_schema.tables " +
                "WHERE table_schema=SCHEMA() AND LOWER(table_name)='mc_promotion'", Integer.class) > 0;
    }
    private String availableIndustries() {
        return ELIGIBLE + " AND TRIM(i.staff_ids)<>'' AND TRIM(i.pitch)<>''" + (hasPromotions()
                ? " AND EXISTS (SELECT 1 FROM mc_promotion p WHERE p.default_for=i.code AND p.deleted_at IS NULL)" : "");
    }
    List<Industry> industries() {
        return db.query("SELECT code,name,pitch,version FROM mc_industry i WHERE "+availableIndustries()+" ORDER BY code",
                (r,n)->new Industry(r.getString(1),r.getString(2),r.getString(3),r.getInt(4)))
                .stream().filter(industry -> visible(industry.code())).toList();
    }
    Industry industry(String code) {
        requireVisible(code);
        return db.query("SELECT code,name,pitch,version FROM mc_industry i WHERE "+availableIndustries()+" AND i.code=?",
                (r,n)->new Industry(r.getString(1),r.getString(2),r.getString(3),r.getInt(4)),code)
                .stream().findFirst().orElseThrow(()->new Problem(404,"该行业当前不可用。"));
    }
    private static String randomKey() { return UUID.randomUUID().toString().replace("-",""); }
    private Claim readClaim(ResultSet r) throws SQLException {
        return new Claim(r.getString("channel_key"),r.getString("industry_code"),r.getString("staff_id"),
                r.getString("group_id"),null);
    }
    private Allocation resume(Claim claim) {
        record Remote(String status,String configId) {}
        var remote = db.queryForObject("SELECT provision_status,remote_config_id FROM mc_channel WHERE channel_key=? FOR UPDATE",
                (r,n)->new Remote(r.getString(1),r.getString(2)),claim.channelKey());
        String state = remote.status();
        if ("READY".equals(state)) {
            if (remote.configId()!=null && !remote.configId().isBlank()
                    && !remote.configId().equals("demo-"+claim.channelKey()))
                return new Allocation(claim,false,remote.configId());
            throw new Problem(409,"客服码缺少有效的企微配置编号，请联系运营核对。");
        }
        if ("RETRY".equals(state)) {
            if (db.update("UPDATE mc_channel SET provision_status='CREATING' WHERE channel_key=? AND remote_config_id IS NULL",
                    claim.channelKey())!=1) throw new Problem(409,"已有关联的企微渠道，请联系运营核对。");
            return new Allocation(claim,true);
        }
        throw new Problem(409, "UNKNOWN".equals(state) ? "企微渠道状态待核对，请联系运营。" : "渠道正在生成，请稍后重试本次领码。若持续未完成，请运营按签发渠道核对。");
    }
    private static final ObjectMapper JSON = new ObjectMapper();
    private record Welcome(String text, String image) {}

    // Caller holds the industry row lock. The version change and the batch of rules are atomic.
    private Welcome welcome(String code, String staff, Welcome fallback) {
        byte[] user = staff.getBytes(StandardCharsets.UTF_8);
        Welcome override = readWelcome("SELECT enabled,parts_json FROM mc_welcome_override WHERE industry_code=? AND staff_id=?",
                fallback, code, user);
        if (override != null) return override;
        Welcome common = readWelcome("SELECT enabled,parts_json FROM mc_welcome_staff WHERE staff_id=?", fallback, user);
        return common == null ? fallback : common;
    }

    private Welcome readWelcome(String query, Welcome fallback, Object... args) {
        try {
            return db.query(query, (r,n) -> {
                if (r.getInt(1)==0) return new Welcome("", "");
                try {
                    String[] parts = JSON.readValue(r.getString(2), String[].class);
                    String text = String.join("\n",parts);
                    if (parts.length>10 || text.length()>1000 || Arrays.stream(parts).anyMatch(t -> t==null || t.isBlank()) || text.isBlank())
                        throw new Problem(409,"客服欢迎语配置有误，请联系运营。");
                    return new Welcome(text, fallback.image());
                } catch (JsonProcessingException malformed) {
                    throw new Problem(409,"客服欢迎语配置有误，请联系运营。");
                }
            },args).stream().findFirst().orElse(null);
        } catch (BadSqlGrammarException e) {
            // Only a missing table on older MySQL databases allows fallback. Never ignore other DB failures.
            if ("42S02".equals(e.getSQLException().getSQLState())) return null;
            throw e;
        }
    }

    private Allocation allocate(String id, String code, String key, Integer expectedVersion) {
        // Lock order is promoter -> industry -> channel in every allocator. This also checks manual disable.
        var enabled = db.queryForObject("SELECT enabled FROM mc_promoter WHERE id=? FOR UPDATE",Integer.class,id);
        if (enabled == null || enabled != 1) throw new Problem(403,"当前地推账号不可用。");
        record Pool(String staff,String group,int version,long cursor,String welcome,String image) {}
        Pool pool = db.query("SELECT staff_ids,group_id,version,claim_seq,welcome_text,welcome_image FROM mc_industry i WHERE i.code=? AND "+ELIGIBLE+" FOR UPDATE",
                (r,n)->new Pool(r.getString(1),r.getString(2),r.getInt(3),r.getLong(4),r.getString(5),r.getString(6)),code)
                .stream().findFirst().orElseThrow(()->new Problem(404,"该行业当前不可用。"));
        if (expectedVersion != null && expectedVersion != pool.version())
            throw new Problem(409,"推广配置已更新，请核对最新话术后重新领码。","PROMOTION_CHANGED");
        Long promotion = hasPromotions() ? db.query(
                "SELECT id FROM mc_promotion WHERE default_for=? AND deleted_at IS NULL",
                (r,n) -> r.getLong(1), code).stream().findFirst()
                .orElseThrow(() -> new Problem(404, "该行业尚未配置推广码。")) : null;
        Claim prior = db.query("SELECT c.* FROM mc_claim a JOIN mc_channel c ON c.channel_key=a.channel_key " +
                "WHERE a.promoter_id=? AND a.request_key=?", (r,n)->readClaim(r),id,key).stream().findFirst().orElse(null);
        if (prior != null) {
            if (!code.equals(prior.industryCode())) throw new Problem(409,"领取凭据与行业不匹配。");
            if (expectedVersion != null && !expectedVersion.equals(db.queryForObject(
                    "SELECT config_version FROM mc_channel WHERE channel_key=?", Integer.class, prior.channelKey())))
                throw new Problem(409,"领码凭据已过期，请重新领码。","CLAIM_EXPIRED");
            return resume(prior);
        }
        List<String> staff = Arrays.stream((pool.staff()==null?"":pool.staff()).split(","))
                .map(String::trim).filter(s->!s.isEmpty()).distinct().toList();
        if (staff.isEmpty()) throw new Problem(409,"该行业未配置接待客服。");
        String next = staff.get(Math.floorMod(pool.cursor(),staff.size()));
        db.update("UPDATE mc_industry SET claim_seq=claim_seq+1 WHERE code=?",code);
        Claim cached = db.query("SELECT * FROM mc_channel WHERE promoter_id=? AND industry_code=? AND staff_id=? " +
                "AND group_id=? AND config_version=? ORDER BY created_at,channel_key",
                (r,n)->readClaim(r),id,code,next,pool.group(),pool.version()).stream().findFirst().orElse(null);
        Allocation allocation;
        if (cached != null) {
            allocation = resume(cached);
        } else {
            // 24 ASCII characters fit the contact-channel state limit. Never encode the promoter identity.
            String channel = randomKey().substring(0,24);
            Welcome message = welcome(code,next,new Welcome(pool.welcome(),pool.image()));
            db.update("INSERT INTO mc_channel(channel_key,promoter_id,industry_code,staff_id,group_id,config_version," +
                    "request_key,welcome_snapshot,welcome_image_snapshot,qr_url,provision_status,created_at) VALUES(?,?,?,?,?,?,?,?,?,NULL,'CREATING',CURRENT_TIMESTAMP)",
                    channel,id,code,next,pool.group(),pool.version(),key,message.text(),message.image());
            if (promotion != null) db.update("INSERT INTO mc_channel_promotion(channel_key,promotion_id) VALUES(?,?)",
                    channel,promotion);
            allocation = new Allocation(new Claim(channel,code,next,pool.group(),null),true);
        }
        db.update("INSERT INTO mc_claim(promoter_id,request_key,channel_key) VALUES(?,?,?)",id,key,allocation.claim().channelKey());
        return allocation;
    }
    Claim claim(String id, String code, String key) {
        return claim(id,code,key,null);
    }
    Claim claim(String id, String code, String key, Integer expectedVersion) {
        if(code==null || key==null || !code.matches("[A-Za-z0-9_-]{1,32}") || !key.matches("[A-Za-z0-9_-]{1,96}"))
            throw new Problem(400,"行业或领取凭据无效。");
        requireVisible(code);
        // Commit the durable reservation before calling the remote platform. No remote calls inside MySQL locks.
        return provision(tx.execute(status->allocate(id,code,key,expectedVersion)));
    }
    private Claim provision(Allocation allocated) {
        Claim claim = allocated.claim();
        String code = claim.industryCode();
        if (!allocated.create()) {
            // Preserve attribution and idempotency, never reuse an old image URL.
            // A read failure must not authorize a second add_contact_way.
            var current = wx.confirmedContact(claim.channelKey(),claim.staffId(),allocated.configId());
            return new Claim(claim.channelKey(),code,claim.staffId(),claim.groupId(),current.qrUrl());
        }
        telemetry.log("claim.provisioning","INFO",claim.channelKey(),"industry="+code);
        WechatGateway.Contact remote = null;
        try {
            remote = wx.createContact(claim.channelKey(),claim.staffId());
            if (remote.qrUrl()==null) {
                // Commit the provider ID before lookup, even if the process stops during the call.
                int linked = db.update("""
                        UPDATE mc_channel SET remote_config_id=?
                        WHERE channel_key=? AND provision_status='CREATING' AND remote_config_id IS NULL
                        """,remote.configId(),claim.channelKey());
                if (linked!=1) throw new Problem(409,"渠道状态已变化，请重新核对。");
                remote = wx.confirmedContact(claim.channelKey(),claim.staffId(),remote.configId());
            }
        } catch (Problem failure) {
            // A retryable read error after creation never permits another add_contact_way.
            String state = remote==null && failure instanceof WechatGateway.SafeRetry ? "RETRY" : "UNKNOWN";
            int changed = db.update("""
                    UPDATE mc_channel SET provision_status=? WHERE channel_key=? AND provision_status='CREATING'
                    AND (remote_config_id IS NULL OR remote_config_id=?)
                    """,state,claim.channelKey(),remote==null ? null : remote.configId());
            telemetry.log("claim_provider_error","ERROR",claim.channelKey(),changed==1 ? "state="+state : "state=changed");
            throw failure;
        }
        int updated = db.update("""
                UPDATE mc_channel SET qr_url=NULL,remote_config_id=COALESCE(remote_config_id,?),provision_status='READY'
                WHERE channel_key=? AND provision_status='CREATING' AND (remote_config_id IS NULL OR remote_config_id=?)
                """,remote.configId(),claim.channelKey(),remote.configId());
        if (updated!=1) throw new Problem(409,"渠道状态已变化，请重新核对。");
        return new Claim(claim.channelKey(),code,claim.staffId(),claim.groupId(),remote.qrUrl());
    }
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> performance(String id, PerformanceQuery query) {
        return query.load(db,id,true);
    }

    // Preserve the original four-field rows for callers of the Java API.
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public Map<String,Object> performance(String id,String type,int page) {
        return new PerformanceQuery(type,"total","","","",page,20,"").load(db,id,false);
    }
}
