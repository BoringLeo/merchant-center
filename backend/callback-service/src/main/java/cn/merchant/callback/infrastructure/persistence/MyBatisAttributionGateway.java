package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.ContactChange;
import cn.merchant.callback.domain.FriendAttribution;
import cn.merchant.callback.domain.gateway.AttributionGateway;
import cn.merchant.callback.infrastructure.persistence.mapper.AttributionMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisAttributionGateway implements AttributionGateway {
    private final AttributionMapper mapper;

    public MyBatisAttributionGateway(AttributionMapper mapper) { this.mapper = mapper; }

    @Override public Optional<Channel> channel(String key, String staff) {
        return Optional.ofNullable(mapper.channel(key, staff)).map(row -> Channel.issued(row.key(), row.staff(),
                row.groupId(), row.snapshot(), row.legacyText(), row.image(), row.status()));
    }

    @Override public boolean addFriend(String merchant, Channel channel, Instant addedAt) {
        if (!Inserts.once(() -> mapper.addFriend(merchant, channel.key(), addedAt))) return false;
        mapper.addFriendStaff(merchant, channel.staff());
        return true;
    }

    @Override public void recordContact(String merchant, String staff, ContactChange change, Instant at) {
        mapper.recordContact(merchant, staff, change, at);
    }

    @Override public boolean restoreContact(String merchant, String staff, Instant at) {
        return mapper.restoreContact(merchant, staff, at) > 0;
    }

    @Override public boolean wasDeleted(String merchant, String staff, Instant at) {
        return mapper.wasDeleted(merchant, staff, at);
    }

    @Override public Optional<FriendAttribution> lockFriend(String merchant) {
        return Optional.ofNullable(mapper.lockFriend(merchant))
                .map(row -> new FriendAttribution(row.channelKey(), row.groupId(), row.addedAt()));
    }

    @Override public boolean addMembership(String merchant, String groupId, Instant joinedAt) {
        if (!Inserts.once(() -> mapper.addMembership(merchant, groupId, joinedAt))) return false;
        mapper.addJoinedRelation(merchant, groupId, joinedAt);
        return true;
    }

    @Override public Set<String> waiting(String groupId) { return mapper.waiting(groupId); }
    @Override public List<String> groupsWithPendingMembers(String status) { return mapper.groupsWithPendingMembers(status); }
    @Override public boolean hasChannel(String groupId) { return mapper.channelCount(groupId) > 0; }
    @Override public boolean dismissed(String groupId) { return mapper.dismissed(groupId); }

    @Override public boolean beginSnapshot(String groupId, Instant requestedAt) {
        mapper.reserveGroup(groupId);
        return mapper.beginSnapshot(groupId, requestedAt) == 1;
    }

    @Override public void reconcile(String groupId, Set<String> current, Instant requestedAt) {
        mapper.reconcile(groupId, current, requestedAt);
    }

    @Override public void dismiss(String groupId, Instant at) {
        mapper.reserveGroup(groupId);
        if (mapper.dismiss(groupId, at) == 1) mapper.dismissMembers(groupId, at);
    }

    @Override public boolean hasProfile(String merchant) { return mapper.profileCount(merchant) > 0; }
    @Override public void addProfileIfAbsent(String merchant, String name) {
        Inserts.once(() -> mapper.addProfile(merchant, name));
    }
}
