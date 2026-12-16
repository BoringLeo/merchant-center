package cn.merchant.callback.application;

import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.gateway.GroupWayGateway.Config;
import cn.merchant.callback.domain.gateway.GroupWayGateway;
import cn.merchant.callback.domain.gateway.PilotDatabase;
import cn.merchant.callback.domain.gateway.WecomGateway;
import java.util.Locale;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("production")
@ConditionalOnProperty(name="merchant.prepare-group-qr", havingValue="true")
public class PilotGroupService {
    private final PilotDatabase database;
    private final GroupWayGateway ways;
    private final WecomGateway client;
    private final Baseline baseline;

    public PilotGroupService(PilotDatabase database, GroupWayGateway ways, WecomGateway client, Baseline baseline) {
        this.database = database;
        this.ways = ways;
        this.client = client;
        this.baseline = baseline;
    }

    public boolean prepare(String expected, String corp, String industry, String staff, String group) {
        if (!expected.matches("[a-zA-Z0-9_]{1,64}") || expected.toLowerCase(Locale.ROOT).contains("demo")
                || !expected.equals(database.mysqlCatalog(true))) {
            throw new IllegalStateException("请使用独立的试点 MySQL，核对库名与自动提交设置。");
        }
        if (baseline.frozenAt().isEmpty() || !baseline.covers(staff, group) || database.containsDemoData()) {
            throw new IllegalStateException("请检查试点库、企业和已冻结的客服及客户群范围。");
        }
        var selected = ways.industry(industry).filter(row -> row.eligible(staff, group))
                .orElseThrow(() -> new IllegalStateException("请先启用行业并核对客服、客户群和欢迎语。"));
        for (String member : selected.staffIds().split(",", -1)) {
            if (!baseline.covers(member.trim(), group)) {
                throw new IllegalStateException("请先为行业全部接待客服和目标群采集试点基线。");
            }
        }
        String key = Keys.hash("group-join-way", corp, group);
        var previous = ways.config(key);
        selected.checkImage(previous.map(Config::image).orElse(null));

        Config current = previous.orElseGet(() -> create(key, group));
        if (current.id() == null) {
            throw new IllegalStateException("上次群码创建结果未确认，请先核实企微配置，禁止重复创建。");
        }
        String url = client.groupQr(group, current.state(), current.id());
        String image = current.image();
        if (image == null) {
            image = client.transferGroupImage(url);
            if (image == null || image.isBlank() || image.length() > 1600) {
                throw new IllegalStateException("群码图片未成功上传。");
            }
            ways.attachImage(key, current.id(), image);
        }
        if (image.equals(selected.image())) return false;
        ways.bind(industry, selected, image);
        return true;
    }

    /** 每步独立提交。请求结果不确定时保留占位，避免重复生成群码。 */
    private Config create(String key, String group) {
        String state = UUID.randomUUID().toString().replace("-", "").substring(0, 24);
        if (!ways.reserve(key, state)) {
            throw new IllegalStateException("另一个群码任务已占用该记录，请稍后核对。");
        }
        String id;
        try {
            id = client.createGroupWay(group, state);
        } catch (WecomGateway.ApiFailure failure) {
            if (!failure.uncertain()) ways.release(key, state);
            throw failure;
        }
        ways.attachId(key, state, id);
        return new Config(state, id, null);
    }
}
