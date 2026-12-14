package cn.merchant.admin.application;

import cn.merchant.admin.domain.gateway.PromoterSummaryGateway;
import cn.merchant.admin.domain.gateway.PromoterSummaryGateway.*;
import cn.merchant.common.Telemetry;
import cn.merchant.common.domain.BusinessException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static cn.merchant.admin.domain.Masking.mask;

@Service
public class PromoterSummaryService {
    private final PromoterSummaryGateway gateway;
    private final Telemetry telemetry;

    public PromoterSummaryService(PromoterSummaryGateway gateway, Telemetry telemetry) {
        this.gateway = gateway;
        this.telemetry = telemetry;
    }

    public record Toggle(Boolean enabled) {}
    public record PromoterDetails(Promoter promoter, List<ChannelInfo> channels, List<FriendInfo> friends,
                                  List<JoinInfo> joined) {}

    public List<Promoter> promoters() { return gateway.list(); }

    private Promoter requirePromoter(String id) {
        var item = gateway.find(id);
        if (item == null) throw new BusinessException(404, "记录不存在");
        return item;
    }

    @Transactional
    public Promoter toggle(String id, Toggle cmd) {
        if (cmd.enabled() == null) throw new BusinessException(400, "请选择账号启停状态");
        gateway.toggle(id, cmd.enabled());
        var item = requirePromoter(id);
        telemetry.log(cmd.enabled()?"admin.promoter.enabled":"admin.promoter.disabled","INFO","","运营已更新地推账号状态");
        return item;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PromoterDetails details(String id) {
        var item = requirePromoter(id);
        var friends = gateway.friends(id).stream()
                .map(r -> new FriendInfo(mask(r.key()), r.channel(), r.addedAt())).toList();
        var joined = gateway.joined(id).stream()
                .map(r -> new JoinInfo(mask(r.key()), r.groupId(), r.joinedAt())).toList();
        return new PromoterDetails(item, gateway.channels(id), friends, joined);
    }
}
