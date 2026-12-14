package cn.merchant.admin;

import cn.merchant.common.Telemetry;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static java.nio.charset.StandardCharsets.UTF_8;

/** All promotion mutations lock the parent industry before changing a configuration or its projection. */
@RestController
@RequestMapping("/api/admin/promotions")
class Promotions {
    private final JdbcTemplate db;
    private final StaffDirectory directory;
    private final Telemetry telemetry;

    Promotions(JdbcTemplate db, StaffDirectory directory, Telemetry telemetry) {
        this.db = db;
        this.directory = directory;
        this.telemetry = telemetry;
    }

    record Promotion(String id,String code,String industryCode,List<String> staffIds,String pitch,
                     long friends,boolean isDefault,int version) {}
    record Edit(String industryCode,List<String> staffIds,String pitch,Integer version) {}
    record Revision(Integer version) {}

    static boolean installed(JdbcTemplate db) {
        return db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name) IN ('mc_promotion','mc_promotion_staff','mc_channel_promotion')
                """,Integer.class)==3;
    }

    static List<String> staff(JdbcTemplate db, String code) {
        return db.query("""
                SELECT DISTINCT s.staff_id FROM mc_promotion p JOIN mc_promotion_staff s ON s.promotion_id=p.id
                WHERE p.industry_code=? AND p.deleted_at IS NULL ORDER BY s.staff_id
                """,(r,n) -> new String(r.getBytes(1),UTF_8),code);
    }

    private void requireInstalled() {
        if (!installed(db)) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "请先执行数据库迁移 009-promotions.sql");
    }

    @GetMapping
    List<Promotion> list() {
        requireInstalled();
        return read(null);
    }

    private List<Promotion> read(Long id) {
        // Count friends before joining staff, so a multi-staff configuration never multiplies totals.
        String sql = """
                SELECT p.id,p.industry_code,p.pitch,p.default_for,p.version,s.staff_id,COALESCE(f.friends,0) AS friends
                FROM mc_promotion p
                LEFT JOIN mc_promotion_staff s ON s.promotion_id=p.id
                LEFT JOIN (SELECT cp.promotion_id,COUNT(*) AS friends FROM mc_channel_promotion cp
                     JOIN mc_friend f ON f.channel_key=cp.channel_key GROUP BY cp.promotion_id) f ON f.promotion_id=p.id
                WHERE p.deleted_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM mc_industry_deleted d WHERE d.industry_code=p.industry_code)
                """ + (id==null ? "" : " AND p.id=?") + " ORDER BY p.id,s.sort_order";
        return db.query(sql, r -> {
            List<Promotion> rows = new ArrayList<>();
            Promotion row = null;
            while (r.next()) {
                long key = r.getLong("id");
                if (row==null || !row.id().equals(Long.toString(key))) {
                    row = new Promotion(Long.toString(key),String.format(Locale.ROOT,"QR-IND-%03d",key),
                            r.getString("industry_code"),new ArrayList<>(),r.getString("pitch"),
                            r.getLong("friends"),r.getString("default_for")!=null,r.getInt("version"));
                    rows.add(row);
                }
                byte[] staffId = r.getBytes("staff_id");
                if (staffId!=null) row.staffIds().add(new String(staffId,UTF_8));
            }
            return rows;
        },id==null ? new Object[]{} : new Object[]{id});
    }

    private Promotion find(long id) {
        return read(id).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND,"推广配置不存在或已删除"));
    }

    private static void checkVersion(Promotion current, Integer version) {
        if (version==null || version<1) throw Operations.invalid("缺少有效的推广配置版本");
        if (current.version()!=version)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"推广配置已更新，请刷新后重试");
    }

    private List<String> validate(List<String> ids) {
        var staff = Management.cleanStaff(ids,true);
        directory.validate(staff);
        return staff;
    }

    @PostMapping(consumes="application/json")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional(isolation=Isolation.READ_COMMITTED)
    Promotion create(@RequestBody Edit input) {
        requireInstalled();
        String code = Management.clean(input.industryCode(),"所属行业",32,true).toUpperCase(Locale.ROOT);
        String pitch = Management.clean(input.pitch(),"地推话术",1000,true);
        var people = validate(input.staffIds());
        var parent = Management.lockIndustry(db,code,null);
        boolean first = defaultId(db,parent.code())==null;
        long id = insert(db,parent.code(),pitch,people,first);
        if (first) project(parent.code(),pitch,people);
        telemetry.log("admin.promotion.created","INFO",Long.toString(id),parent.code());
        return find(id);
    }

    @PatchMapping(value="/{id}",consumes="application/json")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    Promotion edit(@PathVariable long id, @RequestBody Edit input) {
        requireInstalled();
        String pitch = Management.clean(input.pitch(),"地推话术",1000,true);
        var people = validate(input.staffIds());
        var parent = Management.lockIndustry(db,find(id).industryCode(),null);
        var current = find(id);
        checkVersion(current,input.version());
        if (input.industryCode()!=null && !parent.code().equals(input.industryCode()))
            throw Operations.invalid("推广配置不能更换所属行业");
        update(db,id,pitch,people);
        if (current.isDefault()) project(parent.code(),pitch,people);
        WelcomeSettings.prune(db,parent.code(),String.join(",",current.isDefault() ? people : parent.staffIds()));
        telemetry.log("admin.promotion.updated","INFO",current.id(),parent.code());
        return find(id);
    }

    @PatchMapping(value="/{id}/default",consumes="application/json")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    Promotion setDefault(@PathVariable long id, @RequestBody Revision input) {
        requireInstalled();
        var target = find(id);
        checkVersion(target,input.version());
        validate(target.staffIds()); // Never call the external directory while holding an industry lock.
        var parent = Management.lockIndustry(db,target.industryCode(),null);
        var current = find(id);
        checkVersion(current,input.version());
        if (current.isDefault()) return current;
        db.update("UPDATE mc_promotion SET default_for=NULL,version=version+1 WHERE default_for=?",parent.code());
        db.update("UPDATE mc_promotion SET default_for=industry_code,version=version+1 WHERE id=?",id);
        project(parent.code(),current.pitch(),current.staffIds());
        telemetry.log("admin.promotion.default","INFO",current.id(),parent.code());
        return find(id);
    }

    @DeleteMapping(value="/{id}",consumes="application/json")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    Map<String,Boolean> delete(@PathVariable long id, @RequestBody Revision input) {
        requireInstalled();
        var parent = Management.lockIndustry(db,find(id).industryCode(),null);
        var current = find(id);
        checkVersion(current,input.version());
        if (current.isDefault() && db.queryForObject("""
                SELECT COUNT(*) FROM mc_promotion WHERE industry_code=? AND deleted_at IS NULL AND id<>?
                """,Integer.class,parent.code(),id)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"请先将本行业另一条配置设为默认");
        db.update("UPDATE mc_promotion SET default_for=NULL,deleted_at=CURRENT_TIMESTAMP(3),version=version+1 WHERE id=?",id);
        if (current.isDefault()) project(parent.code(),"",List.of());
        WelcomeSettings.prune(db,parent.code(),current.isDefault() ? "" : String.join(",",parent.staffIds()));
        telemetry.log("admin.promotion.deleted","INFO",current.id(),parent.code());
        return Map.of("deleted",true);
    }

    private void project(String code,String pitch,List<String> people) {
        db.update("""
                UPDATE mc_industry SET pitch=?,staff_ids=?,claim_seq=0,version=version+1 WHERE code=?
                """,pitch,String.join(",",people),code);
    }

    // Old clients submit an industry and a default configuration together. Management owns
    // the industry version increment in this path, including the initial insert at version 1.
    static void syncLegacy(JdbcTemplate db,String code,String pitch,List<String> people) {
        Long id = defaultId(db,code);
        if (pitch.isBlank() || people.isEmpty()) {
            if (id!=null) throw new ResponseStatusException(HttpStatus.CONFLICT,"请在推广配置中删除默认配置");
            return;
        }
        if (id==null) insert(db,code,pitch,people,true);
        else update(db,id,pitch,people);
    }

    private static Long defaultId(JdbcTemplate db,String code) {
        return db.query("SELECT id FROM mc_promotion WHERE default_for=? FOR UPDATE",
                (r,n)->r.getLong(1),code).stream().findFirst().orElse(null);
    }

    private static long insert(JdbcTemplate db,String code,String pitch,List<String> people,boolean first) {
        var key = new GeneratedKeyHolder();
        db.update(connection -> {
            var stmt = connection.prepareStatement(
                    "INSERT INTO mc_promotion(industry_code,pitch,default_for) VALUES(?,?,?)",new String[]{"id"});
            stmt.setString(1,code);
            stmt.setString(2,pitch);
            stmt.setString(3,first ? code : null);
            return stmt;
        },key);
        long id = Objects.requireNonNull(key.getKey()).longValue();
        insertStaff(db,id,people);
        return id;
    }

    private static void update(JdbcTemplate db,long id,String pitch,List<String> people) {
        db.update("UPDATE mc_promotion SET pitch=?,version=version+1 WHERE id=?",pitch,id);
        db.update("DELETE FROM mc_promotion_staff WHERE promotion_id=?",id);
        insertStaff(db,id,people);
    }

    private static void insertStaff(JdbcTemplate db,long id,List<String> people) {
        List<Object[]> batch = new ArrayList<>();
        for (var person : people) batch.add(new Object[]{id,person.getBytes(UTF_8),batch.size()+1});
        db.batchUpdate("INSERT INTO mc_promotion_staff(promotion_id,staff_id,sort_order) VALUES(?,?,?)",batch);
    }
}
