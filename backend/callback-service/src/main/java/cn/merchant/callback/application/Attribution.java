package cn.merchant.callback.application;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.ContactChange;
import cn.merchant.callback.domain.gateway.AttributionGateway;
import cn.merchant.common.Telemetry;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
        return channel(key, null);
    }

    public Optional<Channel> channel(String key, String staff) {
        return key == null || key.isBlank() ? Optional.empty() : records.channel(key, staff);
    }

    @Transactional
    public void removeContact(String merchant, String staff, ContactChange change, Instant at) {
        records.recordContact(merchant, staff, change, at, null);
    }

    @Transactional
    public boolean restoreContact(String merchant, String staff, Instant at) {
        return records.restoreContact(merchant, staff, at);
    }

    public boolean wasDeleted(String merchant, String staff, Instant at) {
        return records.wasDeleted(merchant, staff, at);
    }

    @Transactional
    public boolean friend(String merchant, Channel channel, Instant added) {
        records.recordContact(merchant, channel.staff(), ContactChange.ACTIVE, added, channel.key());
        if (!records.addFriend(merchant, channel, added)) return false;
        log.log("friend.added", "INFO", channel.key(), "已记录渠道正式添加");
        return true;
    }

    /** 回调和定时核对会并发到达。锁住归属记录完成校验，唯一键兜底。 */
    @Transactional
    public boolean joined(String merchant, String target, Instant joined) {
        if (target == null || target.isBlank()) return false;
        var friend = records.lockFriend(merchant, target, joined).orElse(null);
        if (friend == null || !friend.accepts(target, joined)) return false;
        if (!records.addMembership(merchant, friend, joined)) return false;
        log.log("group.joined", "INFO", friend.channelKey(), "已核实目标群成员");
        return true;
    }

    /** 只在完整快照上判断离群。每个群独立串行落库，避免慢请求覆盖新结果。 */
    @Transactional
    public int reconcile(String groupId, Instant requestedAt, Set<String> current, Map<String, Instant> candidates) {
        if (!records.beginSnapshot(groupId, requestedAt)) return 0;
        int added = 0;
        for (var entry : candidates.entrySet()) {
            if (joined(entry.getKey(), groupId, entry.getValue())) added++;
        }
        records.reconcile(groupId, current, requestedAt);
        return added;
    }

    @Transactional
    public void dismiss(String groupId, Instant at) {
        records.dismiss(groupId, at);
    }

    boolean dismissed(String groupId) {
        return records.dismissed(groupId);
    }

    Map<String, Instant> watchedMembers(String groupId) {
        return records.watchedMembers(groupId);
    }

    public List<String> activeGroups() {
        return records.groupsWithPendingMembers("READY").stream().filter(group -> !group.isBlank()).toList();
    }

    boolean trackedGroup(String groupId) {
        return groupId != null && !groupId.isBlank() && records.hasChannel(groupId);
    }
}
