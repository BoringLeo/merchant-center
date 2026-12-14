package cn.merchant.admin;

import cn.merchant.common.Telemetry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/promoter-accounts")
class PromoterAccounts {
    private static final int PAGE_SIZE = 15;
    private final JdbcTemplate db;
    private final Telemetry telemetry;

    PromoterAccounts(JdbcTemplate db, Telemetry telemetry) {
        this.db = db;
        this.telemetry = telemetry;
    }

    record Account(String id, String name, boolean enabled, String phone, Instant lastLoginAt) {}
    record Search(String keyword, String status, Integer page) {}
    record Accounts(List<Account> items, long total, int page) {}
    record EditAccount(String name, String phone, Boolean enabled,
                       String previousName, String previousPhone, Boolean previousEnabled) {}
    private record Saved(String name, String phone, boolean enabled) {}
    record PerformanceQuery(String type, String keyword, Integer page, Instant asOf) {}
    record Detail(String merchant, String merchantName, String staff, String groupId, Instant at) {}
    record Performance(List<Detail> items, long friends, long joined, long total, int page, Instant asOf) {}

    private static String keyword(String value) {
        String term = value == null ? "" : value.strip();
        if (term.length() > 128) throw Operations.invalid("搜索内容不能超过 128 个字符");
        return term;
    }

    private static int page(Integer requested, long total) {
        if (requested == null) return 1;
        if (requested < 1) throw Operations.invalid("页码不正确");
        return (int)Math.min(requested, Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE));
    }

    private static String digits(String value) {
        return value.replaceAll("[\\s-]", "").replaceFirst("^\\+86", "");
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "地推人员账号不存在");
    }

    // The search term may be a phone number. Keep it out of URLs and access logs.
    @PostMapping("/search")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Accounts search(@RequestBody Search input) {
        String term = keyword(input.keyword());
        String where = " FROM mc_promoter WHERE 1=1";
        List<Object> args = new ArrayList<>();
        String status = Objects.toString(input.status(), "");
        if (!status.isEmpty()) {
            if (!List.of("enabled", "disabled").contains(status)) throw Operations.invalid("账号状态不正确");
            where += " AND enabled=?";
            args.add(status.equals("enabled") ? 1 : 0);
        }
        if (!term.isEmpty()) {
            where += " AND (LOCATE(LOWER(?),LOWER(display_name))>0 OR LOCATE(LOWER(?),LOWER(id))>0";
            args.add(term);
            args.add(term);
            String phone = digits(term);
            if (phone.matches("[0-9]+")) {
                where += " OR LOCATE(?,phone)>0";
                args.add(phone);
            }
            where += ")";
        }
        long total = db.queryForObject("SELECT COUNT(*)" + where, Long.class, args.toArray());
        int page = page(input.page(), total);
        args.add(PAGE_SIZE);
        args.add((page - 1L) * PAGE_SIZE);
        var items = db.query("SELECT id,display_name,enabled,phone,last_login_at" + where
                + " ORDER BY display_name,id LIMIT ? OFFSET ?", (r,n) -> new Account(
                        r.getString("id"), r.getString("display_name"), r.getBoolean("enabled"),
                        r.getString("phone"), Operations.instant(r,"last_login_at")), args.toArray());
        return new Accounts(items, total, page);
    }

    @PatchMapping("/{id}")
    @Transactional
    java.util.Map<String,Boolean> edit(@PathVariable String id, @RequestBody EditAccount input) {
        if (input.phone() == null || !(input.phone().isEmpty() || input.phone().matches("1[3-9][0-9]{9}")))
            throw Operations.invalid("请输入正确的 11 位手机号");
        String phone = input.phone().isEmpty() ? null : input.phone();
        // A phone-only request from an older client must never reset the account name or status.
        boolean phoneOnly = input.name() == null && input.previousName() == null
                && input.enabled() == null && input.previousEnabled() == null;
        String name = Objects.toString(input.name(), "").strip();
        if (!phoneOnly) {
            if (name.isEmpty() || name.length() > 128 || name.chars().anyMatch(Character::isISOControl))
                throw Operations.invalid("请填写 1 到 128 个字符的地推账号名");
            if (input.enabled() == null || input.previousEnabled() == null || input.previousName() == null)
                throw Operations.invalid("账号信息不完整，请刷新后重试");
        }

        Saved saved = db.query("SELECT display_name,phone,enabled FROM mc_promoter WHERE id=? FOR UPDATE",
                (r,n) -> new Saved(r.getString(1), r.getString(2), r.getBoolean(3)), id)
                .stream().findFirst().orElseThrow(PromoterAccounts::missing);
        if (!Objects.equals(saved.phone(),input.previousPhone()) || (!phoneOnly &&
                (!saved.name().equals(input.previousName()) || saved.enabled() != input.previousEnabled())))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "地推人员账号已被修改，请刷新后重试");
        Saved next = new Saved(phoneOnly ? saved.name() : name, phone, phoneOnly ? saved.enabled() : input.enabled());
        if (!saved.equals(next)) {
            db.update("UPDATE mc_promoter SET display_name=?,phone=?,enabled=? WHERE id=?",
                    next.name(), next.phone(), next.enabled() ? 1 : 0, id);
            if (!saved.name().equals(next.name())) telemetry.log("admin.promoter.name","INFO",id,"已更新地推账号名");
            if (!Objects.equals(saved.phone(),next.phone()))
                telemetry.log("admin.promoter.phone", "INFO", id, phone == null ? "已清空联系手机号" : "已更新联系手机号");
            if (saved.enabled() != next.enabled())
                telemetry.log(next.enabled() ? "admin.promoter.enabled" : "admin.promoter.disabled","INFO",id,"运营已更新地推账号状态");
        }
        return java.util.Map.of("ok",true);
    }

    private static final String FRIENDS = " FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key ";
    private static final String SCOPE = " WHERE c.promoter_id=? AND ";

    @PostMapping("/{id}/performance")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Performance performance(@PathVariable String id, @RequestBody PerformanceQuery input) {
        boolean groups = "joined".equals(input.type());
        if (!groups && !"friend".equals(input.type())) throw Operations.invalid("请选择加企微或进群");
        String term = keyword(input.keyword());
        if (db.queryForObject("SELECT COUNT(*) FROM mc_promoter WHERE id=?",Integer.class,id) == 0) throw missing();
        Instant now = Instant.now();
        Instant asOf = input.asOf() == null || input.asOf().isAfter(now) ? now : input.asOf();
        Timestamp cutoff = Timestamp.from(asOf);
        long friends = db.queryForObject("SELECT COUNT(*)" + FRIENDS + SCOPE + "f.added_at<=?", Long.class, id, cutoff);
        long joined = db.queryForObject("SELECT COUNT(*) " + Conversions.QUALIFIED_JOINS + SCOPE + "j.joined_at<=?", Long.class, id, cutoff);
        String at = groups ? "j.joined_at" : "f.added_at";
        String from = (groups ? Conversions.QUALIFIED_JOINS : FRIENDS)
                + " LEFT JOIN mc_merchant_profile m ON m.merchant_key=f.merchant_key"
                + SCOPE + at + "<=?";
        List<Object> args = new ArrayList<>(List.of(id, cutoff));
        long total = groups ? joined : friends;
        if (!term.isEmpty()) {
            from += " AND LOCATE(LOWER(?),LOWER(m.display_name))>0";
            args.add(term);
            total = db.queryForObject("SELECT COUNT(*) " + from, Long.class, args.toArray());
        }
        int page = page(input.page(), total);
        args.add(PAGE_SIZE);
        args.add((page - 1L) * PAGE_SIZE);
        var items = db.query("SELECT f.merchant_key,m.display_name,c.staff_id,"
                + (groups ? "j.group_id" : "''") + " AS group_id," + at + " AS at_time "
                + from + " ORDER BY at_time DESC,f.merchant_key LIMIT ? OFFSET ?", (r,n) -> new Detail(
                        Management.mask(r.getString("merchant_key")), r.getString("display_name"),
                        r.getString("staff_id"), r.getString("group_id"), Operations.instant(r,"at_time")), args.toArray());
        return new Performance(items, friends, joined, total, page, asOf);
    }
}
