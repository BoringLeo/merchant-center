package cn.merchant.admin;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
class Conversions {
    private final JdbcTemplate db;
    private static final ZoneId BUSINESS_ZONE=ZoneId.of("Asia/Shanghai");
    Conversions(JdbcTemplate db){this.db=db;}
    record Option(String value,String label) {}
    record Dimensions(List<Option> promoters,List<Option> industries,List<String> staff) {}
    record Conversion(String type,Instant at,String merchant,String merchantName,String promoter,String promoterName,String industry,
                      String industryName,String staff,String channel,String groupId) {}
    record ConversionPage(Instant asOf,long friends,long joined,List<Conversion> items,boolean hasMore) {}

    @GetMapping("/conversion-options")
    Dimensions options() {
        return new Dimensions(db.query("SELECT id,display_name FROM mc_promoter ORDER BY display_name,id",
                (r,n)->new Option(r.getString(1),r.getString(2))),
                db.query("SELECT code,name FROM mc_industry ORDER BY code",(r,n)->new Option(r.getString(1),r.getString(2))),
                db.queryForList("SELECT DISTINCT staff_id FROM mc_channel ORDER BY staff_id",String.class));
    }

    static final String QUALIFIED_JOINS = """
            FROM mc_joined j JOIN mc_friend f ON f.merchant_key=j.merchant_key
            JOIN mc_channel c ON c.channel_key=f.channel_key
              AND TRIM(c.group_id)<>'' AND j.group_id=c.group_id AND j.joined_at>=f.added_at
            """;

    private static final String FACTS="""
            FROM (
              SELECT f.merchant_key,f.channel_key,'friend' AS kind,f.added_at AS at_time,'' AS group_id FROM mc_friend f
              UNION ALL
              SELECT f.merchant_key,f.channel_key,'joined' AS kind,j.joined_at AS at_time,j.group_id
                %s
            ) fact
            JOIN mc_channel c ON c.channel_key=fact.channel_key JOIN mc_promoter p ON p.id=c.promoter_id
            JOIN mc_industry i ON i.code=c.industry_code
            """.formatted(QUALIFIED_JOINS);

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    @GetMapping("/conversions")
    ConversionPage records(@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,
               @RequestParam(defaultValue="24") int hours,@RequestParam(defaultValue="") String promoter,
               @RequestParam(defaultValue="") String industry,@RequestParam(defaultValue="") String staff,
               @RequestParam(defaultValue="") String type,@RequestParam(defaultValue="0") int offset,@RequestParam(required=false) Instant until) {
        if(offset<0 || offset>100000 || hours<1 || hours>720) throw Operations.invalid("查询范围不正确");
        if((from==null)!=(to==null) || (from!=null && from.isAfter(to))) throw Operations.invalid("请填写有效的起止日期");
        if(!type.isEmpty() && !List.of("joined","friend").contains(type)) throw Operations.invalid("未知转化类型");
        Instant now=Instant.now(), snapshot=until==null || until.isAfter(now)?now:until;
        Instant lower=from==null?snapshot.minus(hours,ChronoUnit.HOURS):from.atStartOfDay(BUSINESS_ZONE).toInstant();
        StringBuilder where=new StringBuilder(" WHERE fact.at_time>=? AND fact.at_time<=?");
        List<Object> args=new ArrayList<>(List.of(Timestamp.from(lower),Timestamp.from(snapshot)));
        if (to!=null) {
            where.append(" AND fact.at_time<?");
            args.add(Timestamp.from(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant()));
        }
        restrict(where,args,"c.promoter_id",promoter); restrict(where,args,"c.industry_code",industry); restrict(where,args,"c.staff_id",staff);
        long[] totals=db.queryForObject("SELECT COUNT(CASE WHEN kind='friend' THEN 1 END),COUNT(CASE WHEN kind='joined' THEN 1 END) "
                +FACTS+where,(r,n)->new long[]{r.getLong(1),r.getLong(2)},args.toArray());
        restrict(where,args,"fact.kind",type); args.add(offset);
        // Pre-profile deployments can still display the original masked merchant identifier.
        boolean profiles = db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=SCHEMA()
                AND LOWER(table_name)='mc_merchant_profile'
                """, Integer.class) > 0;
        String profileJoin = profiles ? " LEFT JOIN mc_merchant_profile m ON m.merchant_key=fact.merchant_key " : "";
        String profileName = profiles ? "COALESCE(m.display_name,'')" : "''";
        List<Conversion> rows=db.query("""
                SELECT fact.kind,fact.at_time,fact.merchant_key,c.promoter_id,p.display_name,c.industry_code,i.name,
                       c.staff_id,c.channel_key,fact.group_id,%s AS merchant_name
                """.formatted(profileName)+FACTS+profileJoin+where+" ORDER BY fact.at_time DESC,fact.merchant_key,fact.kind LIMIT 41 OFFSET ?",
                (r,n)->new Conversion(r.getString(1),Operations.instant(r,"at_time"),Management.mask(r.getString(3)),
                        r.getString("merchant_name"),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getString(8),r.getString(9),r.getString(10)),args.toArray());
        return new ConversionPage(snapshot,totals[0],totals[1],rows.stream().limit(40).toList(),rows.size()>40);
    }
    private static void restrict(StringBuilder where,List<Object> args,String column,String value) {
        if(value==null || value.isBlank())return;
        if(value.length()>128)throw Operations.invalid("筛选值过长");
        where.append(" AND ").append(column).append("=?");args.add(value);
    }
}
