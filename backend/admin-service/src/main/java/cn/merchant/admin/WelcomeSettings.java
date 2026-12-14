package cn.merchant.admin;

import cn.merchant.common.Telemetry;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static cn.merchant.admin.Operations.invalid;
import static java.nio.charset.StandardCharsets.UTF_8;

@RestController
@RequestMapping("/api/admin/welcome")
class WelcomeSettings {
    record Template(String name, List<String> parts) {}
    record TemplateChange(Template previous, Template updated) {}
    record Rule(String industryCode, String staffId, boolean enabled, List<String> parts) {}
    record Batch(String industryCode, Integer version, List<String> staffIds, Boolean enabled,
                 List<String> parts, Boolean reset) {}
    record StaffRule(String staffId, boolean enabled, List<String> parts, long version) {}
    record Target(String staffId, Long version) {}
    record StaffBatch(List<Target> accounts, Boolean enabled, List<String> parts, Boolean reset) {}
    record Binding(String industryCode, String staffId) {}
    record Snapshot(boolean available, List<Template> templates, List<Rule> overrides,
                    List<StaffRule> staffDefaults, List<Binding> bindings) {}

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final Telemetry telemetry;
    private final StaffDirectory directory;

    WelcomeSettings(JdbcTemplate db, ObjectMapper mapper, Telemetry telemetry) {
        this(db, mapper, telemetry, null);
    }

    @Autowired
    WelcomeSettings(JdbcTemplate db, ObjectMapper mapper, Telemetry telemetry, StaffDirectory directory) {
        this.directory = directory;
        this.db = db;
        this.mapper = mapper;
        this.telemetry = telemetry;
    }

    private static boolean installed(JdbcTemplate db) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name) IN ('mc_welcome_override','mc_welcome_template')
                """, Integer.class) == 2;
    }

    private void requireInstalled() {
        if (!installed(db)) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "请先执行数据库迁移 004-welcome.sql");
    }

    private boolean staffInstalled() {
        return db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name)='mc_welcome_staff'
                """, Integer.class) == 1;
    }

    private static Set<String> assigned(JdbcTemplate db, String code, Collection<String> defaults) {
        var ids = new HashSet<>(defaults);
        if (Promotions.installed(db)) ids.addAll(Promotions.staff(db, code));
        return ids;
    }

    // A removed staff member must not silently regain old settings if added later.
    static void prune(JdbcTemplate db, String code, String staff) {
        if (!installed(db)) return;
        Set<String> retained = assigned(db, code, Arrays.asList(staff.split(",")));
        for (byte[] id : db.query("SELECT staff_id FROM mc_welcome_override WHERE industry_code=?",
                (r,n) -> r.getBytes(1), code)) {
            if (!retained.contains(new String(id, UTF_8)))
                db.update("DELETE FROM mc_welcome_override WHERE industry_code=? AND staff_id=?", code, id);
        }
    }

    @GetMapping
    @Transactional(readOnly = true)
    Snapshot read() {
        return installed(db) ? snapshot() : new Snapshot(false, List.of(), List.of(), null, List.of());
    }

    private Snapshot snapshot() {
        var templates = db.query("SELECT template_name,parts_json FROM mc_welcome_template ORDER BY template_name",
                (r,n) -> new Template(r.getString(1), decode(r.getString(2))));
        var rules = db.query("""
                SELECT o.industry_code,o.staff_id,o.enabled,o.parts_json FROM mc_welcome_override o
                JOIN mc_industry i ON i.code=o.industry_code
                """ + Management.visibleIndustries(db) + " ORDER BY o.industry_code,o.staff_id",
                (r,n) -> new Rule(r.getString(1), new String(r.getBytes(2), UTF_8),
                        r.getInt(3) == 1, decode(r.getString(4))));
        var staff = staffInstalled() ? db.query("""
                SELECT staff_id,enabled,parts_json,version FROM mc_welcome_staff ORDER BY staff_id
                """, (r,n) -> new StaffRule(new String(r.getBytes(1), UTF_8), r.getInt(2) == 1,
                        decode(r.getString(3)), r.getLong(4))) : null;
        List<Binding> bindings = Promotions.installed(db) ? db.query("""
                SELECT DISTINCT p.industry_code,s.staff_id FROM mc_promotion p
                JOIN mc_promotion_staff s ON s.promotion_id=p.id
                JOIN mc_industry i ON i.code=p.industry_code AND p.deleted_at IS NULL
                """ + Management.visibleIndustries(db) + " ORDER BY p.industry_code,s.staff_id",
                (r,n) -> new Binding(r.getString(1), new String(r.getBytes(2), UTF_8))) : List.of();
        return new Snapshot(true, templates, rules, staff, bindings);
    }

    private String templateName(Template input) {
        String name = input == null ? "" : Objects.toString(input.name(), "").strip();
        if (name.isBlank() || name.length()>64 || name.chars().anyMatch(Character::isISOControl))
            throw invalid("模板名须为 1 至 64 个字符，不能包含控制字符");
        return name;
    }

    // Templates are copied into welcome settings, never referenced by name. Compare the exact
    // snapshot opened by the editor while holding its row lock, without updating issued channels.
    private String lockTemplate(Template previous) {
        String name = templateName(previous);
        if (previous.parts()==null) throw invalid("请提供原模板内容");
        var rows = db.query("SELECT template_name,parts_json FROM mc_welcome_template WHERE template_name=? FOR UPDATE",
                (r,n) -> new Template(r.getString(1), decode(r.getString(2))), name);
        if (rows.isEmpty() || !rows.getFirst().equals(previous))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "模板已被修改或删除，请刷新模板列表");
        return name;
    }

    @PostMapping(value="/templates", consumes="application/json")
    @Transactional
    Snapshot save(@RequestBody Template input) {
        requireInstalled();
        String name = templateName(input);
        String json = normalize(input.parts(), true);
        try {
            db.update("INSERT INTO mc_welcome_template(template_name,parts_json) VALUES(?,?)",name,json);
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"模板名已存在，请换一个名称");
        }
        telemetry.log("admin.welcome.template","INFO","","已新增欢迎语模板");
        return snapshot();
    }

    @PatchMapping(value="/templates", consumes="application/json")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Snapshot editTemplate(@RequestBody TemplateChange input) {
        requireInstalled();
        String name = templateName(input.updated());
        String json = normalize(input.updated().parts(), true);
        String previous = lockTemplate(input.previous());
        try {
            db.update("UPDATE mc_welcome_template SET template_name=?,parts_json=? WHERE template_name=?",
                    name, json, previous);
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "模板名已存在，请换一个名称");
        }
        telemetry.log("admin.welcome.template.update","INFO","","已修改欢迎语模板");
        return snapshot();
    }

    @DeleteMapping(value="/templates", consumes="application/json")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Snapshot deleteTemplate(@RequestBody Template previous) {
        requireInstalled();
        String name = lockTemplate(previous);
        db.update("DELETE FROM mc_welcome_template WHERE template_name=?",name);
        telemetry.log("admin.welcome.template.delete","INFO","","已删除欢迎语模板");
        return snapshot();
    }

    @PostMapping(value="/batch", consumes="application/json")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Snapshot batch(@RequestBody Batch input) {
        requireInstalled();
        String code = input.industryCode();
        if (code == null || !code.matches("[A-Za-z0-9_-]{1,32}") || input.version()==null || input.version()<0)
            throw invalid("请选择行业并载入有效的配置版本");
        if (input.staffIds()==null || input.staffIds().isEmpty() || input.staffIds().size()>100)
            throw invalid("每次请选择 1 至 100 名客服");
        boolean reset = Boolean.TRUE.equals(input.reset());
        if (!reset && input.enabled()==null) throw invalid("请选择欢迎语启停状态");
        String json = reset ? null : normalize(input.parts(), input.enabled());
        var industry = Management.lockIndustry(db, code, input.version());
        var members = assigned(db, industry.code(), industry.staffIds());
        Set<String> unique = new LinkedHashSet<>();
        for (String id : input.staffIds()) {
            if (id==null || !members.contains(id) || !unique.add(id))
                throw invalid("客服不属于当前行业或重复选择");
        }
        for (String id : unique) {
            byte[] key = id.getBytes(UTF_8);
            db.update("DELETE FROM mc_welcome_override WHERE industry_code=? AND staff_id=?",industry.code(),key);
            if (!reset) db.update("""
                    INSERT INTO mc_welcome_override(industry_code,staff_id,enabled,parts_json)
                    VALUES(?,?,?,?)
                    """,industry.code(),key,input.enabled()?1:0,json);
        }
        // New claims now use a new channel. Existing QR codes retain their original snapshots.
        db.update("UPDATE mc_industry SET version=version+1 WHERE code=?",industry.code());
        String action = reset ? "撤销行业专属" : input.enabled() ? "启用" : "停用";
        telemetry.log("admin.welcome.batch","INFO",industry.code(),action+"，客服数 "+unique.size());
        return snapshot();
    }

    @PostMapping(value="/staff", consumes="application/json")
    @Transactional(isolation = Isolation.READ_COMMITTED)
    Snapshot staff(@RequestBody StaffBatch input) {
        requireInstalled();
        if (!staffInstalled()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "请先执行数据库迁移 011-staff-settings.sql");
        if (input.accounts()==null || input.accounts().isEmpty() || input.accounts().size()>100)
            throw invalid("每次请选择 1 至 100 名客服");
        boolean reset = Boolean.TRUE.equals(input.reset());
        if (!reset && input.enabled()==null) throw invalid("请选择欢迎语启停状态");
        String json = reset ? null : normalize(input.parts(), input.enabled());
        var versions = new TreeMap<String,Long>();
        for (var account : input.accounts()) {
            if (account==null || account.staffId()==null || account.version()==null || account.version()<0
                    || versions.put(account.staffId(), account.version())!=null)
                throw invalid("客服或版本无效，请刷新后重新选择");
        }
        directory.validate(List.copyOf(versions.keySet()));

        // Lock in catalog order before changing the default used by newly issued channels.
        var affected = db.query("SELECT i.code,i.staff_ids FROM mc_industry i " + Management.visibleIndustries(db)
                        + " ORDER BY i.code FOR UPDATE",
                (r,n) -> Map.entry(r.getString(1), Arrays.stream(r.getString(2).split(",")).map(String::strip).toList()))
                .stream().filter(row -> !Collections.disjoint(row.getValue(), versions.keySet()))
                .map(Map.Entry::getKey).toList();
        for (var entry : versions.entrySet()) {
            var current = db.queryForList("SELECT version FROM mc_welcome_staff WHERE staff_id=? FOR UPDATE",
                    Long.class, entry.getKey().getBytes(UTF_8));
            if (!Objects.equals(entry.getValue(), current.isEmpty() ? 0L : current.getFirst())) throw stale();
        }
        for (var entry : versions.entrySet()) {
            byte[] id = entry.getKey().getBytes(UTF_8);
            if (entry.getValue()>0) db.update("DELETE FROM mc_welcome_staff WHERE staff_id=?", id);
            if (!reset) {
                try {
                    db.update("INSERT INTO mc_welcome_staff(staff_id,enabled,parts_json) VALUES(?,?,?)",
                            id, input.enabled()?1:0, json);
                } catch (DuplicateKeyException conflict) {
                    throw stale();
                }
            }
        }
        for (String code : affected)
            db.update("UPDATE mc_industry SET version=version+1 WHERE code=?", code);
        String action = reset ? "恢复行业默认" : input.enabled() ? "启用" : "停用";
        telemetry.log("admin.welcome.staff","INFO","",action+"，客服数 "+versions.size());
        return snapshot();
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "客服话术已更新，请返回列表刷新后重试");
    }

    private String normalize(List<String> raw, boolean required) {
        if (raw == null) raw = List.of();
        if ((required && raw.isEmpty()) || raw.size()>10) throw invalid("请配置 1 至 10 段欢迎语");
        var parts = raw.stream().map(s -> Objects.toString(s,"").strip()).toList();
        if (parts.stream().anyMatch(String::isBlank)) throw invalid("欢迎语段落不能为空");
        if (String.join("\n",parts).length()>1000) throw invalid("合并后的欢迎语不能超过 1000 个字符");
        try {
            return mapper.writeValueAsString(parts);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("无法保存欢迎语内容",ex);
        }
    }

    private List<String> decode(String json) {
        try {
            return List.of(mapper.readValue(json, String[].class));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("欢迎语配置格式有误",ex);
        }
    }
}
