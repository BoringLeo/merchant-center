package cn.merchant.admin;

import cn.merchant.common.Telemetry;
import java.net.URI;
import java.net.URISyntaxException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
class Management {
    private final JdbcTemplate db;
    private final Telemetry telemetry;
    private final StaffDirectory directory;
    Management(JdbcTemplate db, Telemetry telemetry, StaffDirectory directory) {
        this.db = db;
        this.telemetry = telemetry;
        this.directory = directory;
    }

    record Industry(String code,String name,String pitch,String welcomeText,String welcomeImage,List<String> staffIds,String groupId,boolean enabled,int version,int staffCount,String codeLockReason) {
        Industry withStaffCount(int count) {
            return new Industry(code,name,pitch,welcomeText,welcomeImage,staffIds,groupId,enabled,version,count,codeLockReason);
        }
    }
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties({"welcomeText","welcomeImage","groupId","staffCount","codeLockReason"})
    record Edit(String code,String name,String pitch,List<String> staffIds,Boolean enabled,Integer version) {}
    record Defaults(Integer version,String welcomeText,String groupId,String welcomeImage) {}
    record DeleteIndustry(Integer version) {}
    private record Settings(String name,String pitch,List<String> people,boolean enabled) {
        String staff() { return String.join(",",people); }
    }
    record Promoter(String id,String name,boolean enabled,long claims,long channels,long friends,long joined) {}
    record Toggle(Boolean enabled) {}
    record ChannelInfo(String key,String industry,String staff,String groupId,Instant createdAt) {}
    record FriendInfo(String key,String channel,Instant addedAt) {}
    record JoinInfo(String key,String groupId,Instant joinedAt) {}
    record PromoterDetails(Promoter promoter,List<ChannelInfo> channels,List<FriendInfo> friends,List<JoinInfo> joined) {}

    // Include past and inactive references. Deleting a promotion never releases its historical code.
    private String industrySelect() {
        var tables = db.queryForList("""
                SELECT LOWER(table_name) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name) IN ('mc_promotion','mc_welcome_override')
                """,String.class);
        String promotions = tables.contains("mc_promotion") ? """
                WHEN EXISTS (SELECT 1 FROM mc_promotion p WHERE p.industry_code=i.code)
                    THEN '已关联推广码配置（含历史配置），无法修改行业编码。'
                """ : "";
        String overrides = tables.contains("mc_welcome_override") ? """
                WHEN EXISTS (SELECT 1 FROM mc_welcome_override w WHERE w.industry_code=i.code)
                    THEN '已关联客服专属话术，无法修改行业编码。'
                """ : "";
        return """
                SELECT i.*,CASE
                WHEN i.claim_seq>0 OR EXISTS (SELECT 1 FROM mc_channel c WHERE c.industry_code=i.code)
                    THEN '已有领码渠道，无法修改行业编码。'
                %s%s
                WHEN TRIM(i.staff_ids)<>'' OR TRIM(i.pitch)<>''
                    THEN '已配置接待客服或推广话术，无法修改行业编码。'
                WHEN TRIM(i.group_id)<>'' OR TRIM(i.welcome_text)<>'' OR TRIM(i.welcome_image)<>''
                    THEN '已配置客户群或欢迎消息，无法修改行业编码。'
                ELSE '' END AS code_lock_reason FROM mc_industry i
                """.formatted(promotions,overrides);
    }

    @GetMapping("/industries")
    List<Industry> industries() {
        var rows = db.query(industrySelect() + visibleIndustries(db) + " ORDER BY i.code",
                (r,n) -> readIndustry(r,r.getString("code_lock_reason")));
        if (!Promotions.installed(db)) return rows;
        Map<String,Integer> counts = new HashMap<>();
        db.query("""
                SELECT p.industry_code,COUNT(DISTINCT s.staff_id) FROM mc_promotion p
                JOIN mc_promotion_staff s ON s.promotion_id=p.id WHERE p.deleted_at IS NULL GROUP BY p.industry_code
                """, r -> { counts.put(r.getString(1),r.getInt(2)); });
        return rows.stream().map(i -> i.withStaffCount(counts.getOrDefault(i.code(),0))).toList();
    }

    private static boolean deletionInstalled(JdbcTemplate db) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name)='mc_industry_deleted'
                """, Integer.class) == 1;
    }

    // Preserve read and edit support for legacy databases pending migration 005.
    static String visibleIndustries(JdbcTemplate db) {
        return deletionInstalled(db)
                ? "WHERE NOT EXISTS (SELECT 1 FROM mc_industry_deleted d WHERE d.industry_code=i.code)" : "";
    }

    // All configuration writers take the parent row lock before checking the deletion marker.
    static Industry lockIndustry(JdbcTemplate db, String code, Integer version) {
        var item = db.query("SELECT * FROM mc_industry WHERE code=? FOR UPDATE",
                (r,n) -> readIndustry(r), code).stream().findFirst().orElseThrow(Management::missing);
        if (deletionInstalled(db) && !db.query("""
                SELECT industry_code FROM mc_industry_deleted WHERE industry_code=? FOR UPDATE
                """, (r,n) -> r.getString(1), item.code()).isEmpty()) throw missing();
        if (version!=null && item.version()!=version)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"此行业配置已更新，请刷新后重试");
        return item;
    }

    private static Industry readIndustry(ResultSet r) throws SQLException {
        return readIndustry(r,"");
    }

    private static Industry readIndustry(ResultSet r,String lockReason) throws SQLException {
        String staff = r.getString("staff_ids");
        List<String> staffIds = staff == null || staff.isBlank() ? List.of() : Arrays.stream(staff.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new Industry(r.getString("code"),r.getString("name"),r.getString("pitch"),r.getString("welcome_text"),r.getString("welcome_image"),
                staffIds,r.getString("group_id"),r.getInt("enabled")!=0,r.getInt("version"),staffIds.size(),lockReason);
    }

    private static String normalizeCode(String raw,boolean split) {
        String supplied = clean(raw,"行业编码",32,true);
        if (!supplied.matches(split ? "[A-Za-z][A-Za-z0-9_-]{0,31}" : "[A-Za-z][A-Za-z0-9_]{0,31}"))
            throw Operations.invalid("行业编码须以英文字母开头，仅可包含英文字母、数字、下划线" + (split ? "和连字符" : ""));
        return supplied.toUpperCase(Locale.ROOT);
    }

    private static ResponseStatusException duplicateCode() {
        return new ResponseStatusException(HttpStatus.CONFLICT,"行业编码已使用（含已删除行业），请更换编码");
    }

    @Transactional
    @PostMapping(value = "/industries", consumes = "application/json")
    @ResponseStatus(HttpStatus.CREATED)
    Industry create(@RequestBody Edit cmd) {
        boolean split = Promotions.installed(db);
        String code = normalizeCode(cmd.code(),split);
        Settings fields = settings(cmd,split);
        if (!fields.people().isEmpty()) directory.validate(fields.people());
        try {
            db.update("""
                    INSERT INTO mc_industry(code,name,pitch,welcome_text,welcome_image,staff_ids,group_id,enabled)
                    VALUES(?,?,?,'','',?,'',?)
                    """,code,fields.name(),fields.pitch(),fields.staff(),fields.enabled()?1:0);
        } catch (DuplicateKeyException duplicate) {
            throw duplicateCode();
        }
        if (split) Promotions.syncLegacy(db,code,fields.pitch(),fields.people());
        telemetry.log("admin.industry.created","INFO",code,"已创建行业配置");
        return industry(code);
    }

    private static boolean metadataOnly(Edit cmd) {
        return cmd.pitch()==null && cmd.staffIds()==null;
    }

    private static Settings settings(Edit cmd, boolean split) {
        if (cmd.enabled()==null) throw Operations.invalid("请选择行业启停状态");
        String name = clean(cmd.name(), "行业名称", 64, true);
        boolean required = cmd.enabled() && !(split && metadataOnly(cmd));
        String pitch = clean(cmd.pitch(), "地推话术", 1000, required);
        return new Settings(name,pitch,cleanStaff(cmd.staffIds(),required),cmd.enabled());
    }

    static List<String> cleanStaff(List<String> ids, boolean required) {
        List<String> people = ids==null ? List.of() : ids;
        Set<String> unique = new LinkedHashSet<>();
        for (String value : people) {
            String id = clean(value,"客服 ID",64,true);
            if (invalidId(id)) throw Operations.invalid("单个接待客服 ID 不能包含空白或逗号");
            if (!unique.add(id)) throw Operations.invalid("接待客服 ID 重复");
        }
        String staff = String.join(",",unique);
        if (staff.length()>1000) throw Operations.invalid("客服 ID 列表过长");
        if (required && unique.isEmpty()) throw Operations.invalid("请选择接待客服");
        return List.copyOf(unique);
    }

    private static boolean invalidId(String id) {
        return id.matches("(?sU).*[\\s,，].*");
    }

    // The caller holds the parent lock. Check references again, even if the original form was editable.
    private String renameIfUnused(Industry current, String requested, boolean split) {
        if (requested==null || requested.equals(current.code())) return current.code();
        String next = normalizeCode(requested,split);
        if (next.equals(current.code())) return current.code();
        String reason = db.queryForObject(industrySelect() + " WHERE i.code=?",
                (r,n) -> r.getString("code_lock_reason"), current.code());
        if (!reason.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,reason);
        if (db.queryForObject("SELECT COUNT(*) FROM mc_industry WHERE code=?",Integer.class,next)>0)
            throw duplicateCode();
        try {
            db.update("UPDATE mc_industry SET code=? WHERE code=?", next,current.code());
        } catch (DuplicateKeyException duplicate) {
            throw duplicateCode();
        } catch (DataIntegrityViolationException referenced) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"行业编码已被其他业务引用，无法修改。");
        }
        telemetry.log("admin.industry.renamed","INFO",next,"原编码="+current.code());
        return next;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    @PatchMapping("/industries/{code}")
    Industry edit(@PathVariable String code, @RequestBody Edit cmd) {
        if (cmd.version()==null || cmd.version()<0) throw Operations.invalid("缺少有效的配置版本");
        boolean split = Promotions.installed(db);
        Settings fields = settings(cmd,split);
        if (split && metadataOnly(cmd)) {
            Industry current = lockIndustry(db,code,cmd.version());
            String savedCode = renameIfUnused(current,cmd.code(),split);
            db.update("UPDATE mc_industry SET name=?,enabled=?,version=version+1 WHERE code=?",
                    fields.name(),fields.enabled()?1:0,savedCode);
            telemetry.log("admin.industry.updated","INFO",savedCode,"已更新行业名称或启停状态");
            return industry(savedCode);
        }
        // Never hold an industry row lock while querying the remote staff directory.
        // An operator can still disable an industry after a member has left the company.
        if (fields.enabled()) directory.validate(fields.people());
        else if (!fields.people().isEmpty()) {
            Industry current = db.query("SELECT * FROM mc_industry WHERE code=?", (r,n)->readIndustry(r),code)
                    .stream().findFirst().orElseThrow(Management::missing);
            List<String> added = fields.people().stream().filter(id -> !current.staffIds().contains(id)).toList();
            if (!added.isEmpty()) directory.validate(added);
        }
        Industry before = lockIndustry(db, code, cmd.version());
        String savedCode = renameIfUnused(before,cmd.code(),split);
        int count = db.update("""
                UPDATE mc_industry SET name=?,pitch=?,staff_ids=?,enabled=?,version=version+1
                WHERE code=? AND version=?
                """,fields.name(),fields.pitch(),fields.staff(),fields.enabled()?1:0,savedCode,cmd.version());
        if (count==0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"此配置已被修改，请重新载入后编辑");
        }
        if (split && (!before.pitch().equals(fields.pitch()) || !before.staffIds().equals(fields.people())))
            Promotions.syncLegacy(db,savedCode,fields.pitch(),fields.people());
        WelcomeSettings.prune(db, savedCode, fields.staff());
        telemetry.log("admin.industry.updated","INFO",savedCode,"已更新行业配置版本");
        return industry(savedCode);
    }

    // Only the welcome settings page owns these fields. Saving a pitch cannot erase them.
    @Transactional
    @PatchMapping(value="/welcome/defaults/{code}", consumes="application/json")
    Industry defaults(@PathVariable String code, @RequestBody Defaults cmd) {
        if (cmd.version()==null || cmd.version()<0) throw Operations.invalid("缺少有效的配置版本");
        Industry current = lockIndustry(db, code, cmd.version());
        String text = cmd.welcomeText()==null ? current.welcomeText() :
                clean(cmd.welcomeText(), "默认欢迎语", 1000, false);
        String group = cmd.groupId()==null ? current.groupId() : clean(cmd.groupId(), "客户群 ID", 128, false);
        if (invalidId(group)) throw Operations.invalid("客户群 ID 不能包含空白或逗号");
        String image = cmd.welcomeImage()==null ?
                (group.equals(current.groupId()) ? current.welcomeImage() : "") : welcomeImage(cmd.welcomeImage());
        if (group.isEmpty() && !image.isEmpty()) throw Operations.invalid("配置群码素材前请选择目标群");
        if (!group.equals(current.groupId()) && !image.isEmpty() && image.equals(current.welcomeImage()))
            throw Operations.invalid("切换目标群后请更换或清空原群码素材");
        db.update("""
                UPDATE mc_industry SET welcome_text=?,welcome_image=?,group_id=?,version=version+1
                WHERE code=? AND version=?
                """,text,image,group,current.code(),current.version());
        telemetry.log("admin.welcome.defaults","INFO",current.code(),"已更新默认欢迎消息");
        return industry(current.code());
    }

    @Transactional
    @DeleteMapping(value="/industries/{code}", consumes="application/json")
    Map<String,Boolean> deleteIndustry(@PathVariable String code, @RequestBody DeleteIndustry cmd) {
        if (cmd.version()==null || cmd.version()<0) throw Operations.invalid("缺少有效的配置版本");
        if (!deletionInstalled(db)) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "请先执行数据库迁移 005-industry-delete.sql");
        Industry item = lockIndustry(db, code, cmd.version());
        if (item.enabled()) throw new ResponseStatusException(HttpStatus.CONFLICT,"请先停用该行业，再删除");
        db.update("INSERT INTO mc_industry_deleted(industry_code) VALUES(?)",item.code());
        db.update("UPDATE mc_industry SET version=version+1 WHERE code=?",item.code());
        telemetry.log("admin.industry.deleted","INFO",item.code(),"已删除停用行业，保留历史关联");
        return Map.of("deleted",true);
    }

    private Industry industry(String code) {
        Industry item = db.queryForObject(industrySelect() + " WHERE i.code=?",
                (r,n) -> readIndustry(r,r.getString("code_lock_reason")),code);
        return Promotions.installed(db) ? item.withStaffCount(Promotions.staff(db,item.code()).size()) : item;
    }

    private static String welcomeImage(String supplied) {
        if (supplied == null) return null; // Older clients omit this field on unrelated edits.
        String image = clean(supplied, "欢迎消息群码素材", 1600, false);
        if (image.isEmpty()) return image;
        if (image.length()<=518 && image.matches("media:[A-Za-z0-9_\\-]+")) return image;
        try {
            URI uri = new URI(image);
            String host=uri.getHost()==null?"":uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getPort()==-1 && uri.getPath()!=null && uri.getPath().length()>1
                    && (host.endsWith(".qpic.cn") || host.equals("wwcdn.weixin.qq.com"))
                    && uri.getRawUserInfo() == null && uri.getRawFragment() == null) return image;
        } catch (URISyntaxException ignored) {
            // The same field-level error applies to malformed URLs and media identifiers.
        }
        throw Operations.invalid("请填写企业上传素材的 HTTPS 地址或 media:素材ID，留空沿用客户群映射");
    }

    static String clean(String raw, String label, int max, boolean required) {
        String value = raw==null ? "" : raw.replaceAll("(?U)^\\s+|\\s+$","");
        if (required && value.isEmpty()) throw Operations.invalid("请填写"+label);
        if (value.length()>max) throw Operations.invalid(label+"过长");
        return value;
    }

    private static final String PROMOTERS = """
            SELECT p.id,p.display_name,p.enabled,
             (SELECT COUNT(*) FROM mc_claim a WHERE a.promoter_id=p.id) AS claim_count,
             (SELECT COUNT(*) FROM mc_channel c WHERE c.promoter_id=p.id) AS channel_count,
             (SELECT COUNT(*) FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key WHERE c.promoter_id=p.id) AS friend_count,
             (SELECT COUNT(*) %s WHERE c.promoter_id=p.id) AS joined_count
            FROM mc_promoter p
            """.formatted(Conversions.QUALIFIED_JOINS);

    private static Promoter readPromoter(ResultSet r) throws SQLException {
        return new Promoter(r.getString("id"),r.getString("display_name"),r.getInt("enabled")!=0,r.getLong("claim_count"),
                r.getLong("channel_count"),r.getLong("friend_count"),r.getLong("joined_count"));
    }

    @GetMapping("/promoters")
    List<Promoter> promoters() {
        return db.query(PROMOTERS+" ORDER BY p.display_name,p.id", (r,n)->readPromoter(r));
    }

    private static ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND,"记录不存在"); }

    @Transactional
    @PatchMapping("/promoters/{id}")
    Promoter toggle(@PathVariable String id, @RequestBody Toggle cmd) {
        if (cmd.enabled()==null) throw Operations.invalid("请选择账号启停状态");
        // Check existence separately because repeated updates may report zero changed rows on MySQL.
        if (db.queryForObject("SELECT COUNT(*) FROM mc_promoter WHERE id=?",Integer.class,id)==0) throw missing();
        db.update("UPDATE mc_promoter SET enabled=? WHERE id=?",cmd.enabled()?1:0,id);
        telemetry.log(cmd.enabled()?"admin.promoter.enabled":"admin.promoter.disabled","INFO","","运营已更新地推账号状态");
        return promoter(id);
    }

    private Promoter promoter(String id) {
        return db.query(PROMOTERS+" WHERE p.id=?", (r,n)->readPromoter(r),id).stream().findFirst().orElseThrow(Management::missing);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    @GetMapping("/promoters/{id}")
    PromoterDetails details(@PathVariable String id) {
        Promoter p = promoter(id);
        List<ChannelInfo> channels = db.query("""
                SELECT channel_key,industry_code,staff_id,group_id,created_at FROM mc_channel
                WHERE promoter_id=? ORDER BY created_at DESC,channel_key LIMIT 50
                """,(r,n)->new ChannelInfo(r.getString(1),r.getString(2),r.getString(3),r.getString(4),Operations.instant(r,"created_at")),id);
        List<FriendInfo> friends = db.query("""
                SELECT f.merchant_key,f.channel_key,f.added_at FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key
                WHERE c.promoter_id=? ORDER BY f.added_at DESC,f.merchant_key LIMIT 50
                """,(r,n)->new FriendInfo(mask(r.getString(1)),r.getString(2),Operations.instant(r,"added_at")),id);
        List<JoinInfo> joined = db.query("""
                SELECT j.merchant_key,j.group_id,j.joined_at %s WHERE c.promoter_id=?
                ORDER BY j.joined_at DESC,j.merchant_key LIMIT 50
                """.formatted(Conversions.QUALIFIED_JOINS),(r,n)->new JoinInfo(mask(r.getString(1)),r.getString(2),Operations.instant(r,"joined_at")),id);
        return new PromoterDetails(p,channels,friends,joined);
    }

    static String mask(String id) { return "···"+id.substring(Math.max(0,id.length()-6)); }
}
