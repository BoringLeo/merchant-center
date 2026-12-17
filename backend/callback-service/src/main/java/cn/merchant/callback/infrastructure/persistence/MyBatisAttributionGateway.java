package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.ChannelState;
import cn.merchant.callback.domain.ContactTimeline;
import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.ContactChange;
import cn.merchant.callback.domain.FriendAttribution;
import cn.merchant.callback.domain.gateway.AttributionGateway;
import cn.merchant.callback.infrastructure.persistence.mapper.AttributionMapper;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisAttributionGateway implements AttributionGateway {
    private final AttributionMapper mapper;

    public MyBatisAttributionGateway(AttributionMapper mapper) { this.mapper = mapper; }

    @Override public Optional<Channel> channel(String key, String staff) {
        return Optional.ofNullable(mapper.channel(ChannelState.parse(key), staff)).map(row -> Channel.issued(row.key(), row.staff(),
                row.groupId(), row.snapshot(), row.legacyText(), row.image(), row.status()));
    }

    @Override public boolean addFriend(String merchant, Channel channel, Instant addedAt) {
        if (!Inserts.once(() -> mapper.addFriend(merchant, channel.key(), addedAt))) return false;
        mapper.addFriendStaff(merchant, channel.staff());
        return true;
    }

    @Override public void recordContact(String merchant, String staff, ContactChange change, Instant at, String channel) {
        // 同一对关系串行写入；先落动作，再按事件时间计算当前关系，避免慢回调覆盖新状态。
        mapper.reserveContact(merchant, staff, at);
        String action = change == ContactChange.ACTIVE ? "ADD" : change.name();
        String key = Keys.hash("contact", merchant, staff, action, at.toString(), channel == null ? "" : channel);
        mapper.appendEvent(key, merchant, staff, action, at, channel, null, "CALLBACK");
        var timeline = ContactTimeline.replay(mapper.contactEvents(merchant, staff));
        timeline.corrections().forEach(mapper::correctDeletion);
        mapper.projectContact(merchant, staff, timeline);
        if (channel != null) {
            for (var join : mapper.lateJoins(merchant, channel, at)) {
                mapper.correctMembership(merchant, join);
                mapper.correctGroupEvents(merchant, join);
            }
        }
    }

    @Override public boolean restoreContact(String merchant, String staff, Instant at) {
        if (!mapper.knownContact(merchant, staff)) return false;
        recordContact(merchant, staff, ContactChange.ACTIVE, at, null);
        return true;
    }

    @Override public boolean wasDeleted(String merchant, String staff, Instant at) {
        return mapper.wasDeleted(merchant, staff, at);
    }

    @Override public Optional<FriendAttribution> lockFriend(String merchant, String groupId, Instant joinedAt) {
        return Optional.ofNullable(mapper.lockFriend(merchant, groupId, joinedAt));
    }

    @Override public boolean addMembership(String merchant, FriendAttribution friend, Instant joinedAt) {
        String group = friend.groupId();
        // 首次事实为兼容旧报表保留；重入和进入其他目标群都要单独写入历史。
        mapper.addMembership(merchant, group, joinedAt);
        mapper.addJoinedRelation(merchant, friend, joinedAt);
        String key = Keys.hash("member", merchant, group, joinedAt.toString());
        mapper.appendEvent(key, merchant, friend.staffId(), "JOIN", joinedAt, friend.channelKey(), group, "SNAPSHOT");
        return true;
    }

    @Override public Map<String, Instant> watchedMembers(String groupId) {
        var watched = new HashMap<String, Instant>();
        for (var row : mapper.watchedMembers(groupId)) {
            watched.put(row.merchant(), row.joinedAt() == null ? Instant.EPOCH : row.joinedAt());
        }
        return watched;
    }

    @Override public List<String> groupsWithPendingMembers(String status) { return mapper.groupsWithPendingMembers(status); }
    @Override public boolean hasChannel(String groupId) { return mapper.channelCount(groupId) > 0; }
    @Override public boolean dismissed(String groupId) { return mapper.dismissed(groupId); }

    @Override public boolean beginSnapshot(String groupId, Instant requestedAt) {
        mapper.reserveGroup(groupId);
        return mapper.beginSnapshot(groupId, requestedAt) == 1;
    }

    @Override public void reconcile(String groupId, Set<String> current, Instant requestedAt) {
        mapper.recordExits(groupId, current, "LEFT", requestedAt);
        mapper.updateExits(groupId, current, "LEFT", requestedAt);
    }

    @Override public void dismiss(String groupId, Instant at) {
        mapper.reserveGroup(groupId);
        if (mapper.dismiss(groupId, at) == 1) {
            mapper.recordExits(groupId, Set.of(), "DISMISSED", at);
            mapper.updateExits(groupId, Set.of(), "DISMISSED", at);
        }
    }

    @Override public boolean hasProfile(String merchant) { return mapper.profileCount(merchant) > 0; }
    @Override public void addProfileIfAbsent(String merchant, String name) {
        Inserts.once(() -> mapper.addProfile(merchant, name));
    }
}
