package cn.merchant.callback.application;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.gateway.AttributionGateway;
import cn.merchant.common.Telemetry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Attribution {
    private final AttributionGateway records;
    private final Telemetry log;

    public Attribution(AttributionGateway records, Telemetry log) {
        this.records = records;
        this.log = log;
    }

    public Optional<Channel> channel(String key) {
        return key == null || key.isBlank() ? Optional.empty() : records.channel(key);
    }

    public boolean friend(String merchant, Channel channel, Instant added) {
        if (!records.addFriend(merchant, channel.key(), added)) return false;
        log.log("friend.added", "INFO", channel.key(), "已记录渠道正式添加");
        return true;
    }

    /** 回调和定时核对会并发到达。锁住归属记录完成校验，唯一键兜底。 */
    @Transactional
    public boolean joined(String merchant, String target, Instant joined) {
        if (target == null || target.isBlank()) return false;
        var friend = records.lockFriend(merchant).orElse(null);
        if (friend == null || !friend.accepts(target, joined)) return false;
        if (!records.addMembership(merchant, target, joined)) return false;
        log.log("group.joined", "INFO", friend.channelKey(), "已核实目标群成员");
        return true;
    }

    Set<String> awaitingGroup(String groupId) {
        return groupId == null || groupId.isBlank() ? Set.of() : records.waiting(groupId);
    }

    public List<String> activeGroups() {
        return records.groupsWithPendingMembers("READY").stream().filter(group -> !group.isBlank()).toList();
    }

    boolean trackedGroup(String groupId) {
        return groupId != null && !groupId.isBlank() && records.hasChannel(groupId);
    }
}
