package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.Channel;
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

    @Override public Optional<Channel> channel(String key) {
        return Optional.ofNullable(mapper.channel(key)).map(row -> Channel.issued(row.key(), row.staff(),
                row.groupId(), row.snapshot(), row.legacyText(), row.image(), row.status()));
    }

    @Override public boolean addFriend(String merchant, String channel, Instant addedAt) {
        return Inserts.once(() -> mapper.addFriend(merchant, channel, addedAt));
    }

    @Override public Optional<FriendAttribution> lockFriend(String merchant) {
        return Optional.ofNullable(mapper.lockFriend(merchant))
                .map(row -> new FriendAttribution(row.channelKey(), row.groupId(), row.addedAt()));
    }

    @Override public boolean addMembership(String merchant, String groupId, Instant joinedAt) {
        return Inserts.once(() -> mapper.addMembership(merchant, groupId, joinedAt));
    }

    @Override public Set<String> waiting(String groupId) { return mapper.waiting(groupId); }
    @Override public List<String> groupsWithPendingMembers(String status) { return mapper.groupsWithPendingMembers(status); }
    @Override public boolean hasChannel(String groupId) { return mapper.channelCount(groupId) > 0; }
    @Override public boolean hasProfile(String merchant) { return mapper.profileCount(merchant) > 0; }
    @Override public void addProfileIfAbsent(String merchant, String name) {
        Inserts.once(() -> mapper.addProfile(merchant, name));
    }
}
