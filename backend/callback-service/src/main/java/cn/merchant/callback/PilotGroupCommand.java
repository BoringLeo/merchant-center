package cn.merchant.callback;

import cn.merchant.common.GroupJoinWay;
import java.util.Locale;
import java.util.UUID;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.WebApplicationContext;

/** Offline operator command. Never installed as a web endpoint or an automatic startup job. */
@Component
@Profile("production")
@ConditionalOnProperty(name="merchant.prepare-group-qr", havingValue="true")
class PilotGroupCommand implements ApplicationRunner {
    private final Environment env;
    private final ConfigurableApplicationContext context;
    private final JdbcTemplate db;
    private final WecomClient client;
    private final Baseline baseline;

    PilotGroupCommand(Environment env, ConfigurableApplicationContext context, JdbcTemplate db,
                      WecomClient client, Baseline baseline) {
        this.env=env;
        this.context=context;
        this.db=db;
        this.client=client;
        this.baseline=baseline;
    }

    @Override public void run(ApplicationArguments args) {
        if (context instanceof WebApplicationContext ||
                !"none".equalsIgnoreCase(env.getProperty("spring.main.web-application-type")) ||
                env.getProperty("merchant.baseline.run", Boolean.class, false)) {
            throw new IllegalStateException("请单独运行非 Web 群码命令。");
        }
        String expected=required("WECOM_PILOT_DATABASE");
        String dbName=db.execute((ConnectionCallback<String>) c ->
                "MySQL".equals(c.getMetaData().getDatabaseProductName()) && c.getAutoCommit() ? c.getCatalog() : null);
        if (!expected.matches("[a-zA-Z0-9_]{1,64}") || !expected.equals(dbName)
                || expected.toLowerCase(Locale.ROOT).contains("demo")) {
            throw new IllegalStateException("请使用独立的试点 MySQL，核对库名与自动提交设置。");
        }
        required("WECOM_APP_SECRET");
        boolean changed=prepare(required("WECOM_CORP_ID"),required("WECOM_PILOT_INDUSTRY"),
                required("WECOM_PILOT_STAFF"),required("WECOM_PILOT_GROUP"));
        System.out.println(changed ? "已绑定企微群码素材，请重新签发客服码。" : "已核对既有群码和群归属，未修改行业。");
        context.close();
    }

    private String required(String key) {
        String value=env.getRequiredProperty(key);
        if (value.isBlank() || !value.equals(value.strip())) throw new IllegalArgumentException("请核对 "+key);
        return value;
    }

    private record Industry(int version, String image) {}
    private record Config(String state, String id, String image) {}

    boolean prepare(String corp, String industry, String staff, String group) {
        if (baseline.frozenAt().isEmpty() || !baseline.covers(staff,group)
                || db.queryForObject("SELECT COUNT(*) FROM mc_promoter WHERE open_id LIKE 'demo-open-%'",Integer.class)!=0
                || db.queryForObject("SELECT COUNT(*) FROM mc_channel WHERE remote_config_id LIKE 'demo-%' OR qr_url LIKE '/demo/%'",Integer.class)!=0)
            throw new IllegalStateException("请检查试点库、企业和已冻结的客服及客户群范围。");
        var selections=db.query("""
                SELECT version,welcome_image FROM mc_industry
                WHERE code=? AND enabled=1 AND staff_ids=? AND group_id=? AND TRIM(welcome_text)<>''
                """,(r,n)->new Industry(r.getInt(1),r.getString(2)),industry,staff,group);
        if (selections.size()!=1) throw new IllegalStateException("请先启用单客服行业并核对群、欢迎语。");
        var selected=selections.get(0);
        String key=Keys.hash("group-join-way",corp,group);
        var rows=db.query("SELECT state_key,config_id,uploaded_image FROM mc_group_join_way WHERE target_key=?",
                (r,n)->new Config(r.getString(1),r.getString(2),r.getString(3)),key);
        Config current=rows.isEmpty()?null:rows.get(0);
        if (!selected.image().isBlank() && (current==null || !selected.image().equals(current.image())))
            throw new IllegalStateException("已有手工或其他群的图片，请先由运营核对，未覆盖。");
        GroupJoinWay api=client.groupJoinWays();
        if (current==null) {
            String state=UUID.randomUUID().toString().replace("-","").substring(0,24);
            try {
                db.update("INSERT INTO mc_group_join_way(target_key,state_key) VALUES(?,?)",key,state);
            } catch (DuplicateKeyException busy) {
                throw new IllegalStateException("另一个群码任务已占用该记录，请稍后核对。");
            }
            String id;
            try {
                id=api.create(group,state);
            } catch (WecomClient.ApiFailure ex) {
                if (!ex.uncertain()) release(key,state);
                throw ex;
            } catch (GroupJoinWay.Failure ex) {
                if (!ex.uncertain()) release(key,state);
                throw ex;
            }
            // Commit the remote ID before fetching or uploading any image. Never issue twice after a timeout.
            one(db.update("UPDATE mc_group_join_way SET config_id=? WHERE target_key=? AND state_key=? AND config_id IS NULL",
                    id,key,state));
            current=new Config(state,id,null);
        }
        if (current.id()==null)
            throw new IllegalStateException("上次群码创建结果未确认，请先核实企微配置，禁止重复创建。");
        GroupJoinWay.Qr qr=api.get(group,current.state(),current.id());
        String image=current.image();
        if (image==null) {
            image=client.transferGroupImage(qr.qrUrl());
            if (image==null || image.isBlank() || image.length()>1600)
                throw new IllegalStateException("群码图片未成功上传。");
            one(db.update("UPDATE mc_group_join_way SET uploaded_image=? WHERE target_key=? AND config_id=? AND uploaded_image IS NULL",
                    image,key,current.id()));
        }
        if (image.equals(selected.image())) return false;
        one(db.update("""
            UPDATE mc_industry SET welcome_image=?, version=version+1
            WHERE code=? AND version=? AND enabled=1 AND staff_ids=? AND group_id=? AND welcome_image=?
            """,image,industry,selected.version(),staff,group,selected.image()));
        return true;
    }

    private void release(String key,String state) {
        db.update("DELETE FROM mc_group_join_way WHERE target_key=? AND state_key=? AND config_id IS NULL",key,state);
    }

    private static void one(int count) {
        if (count!=1) throw new IllegalStateException("配置已变化，未覆盖，请重新核对。");
    }
}
