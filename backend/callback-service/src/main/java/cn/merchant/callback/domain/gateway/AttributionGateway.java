package cn.merchant.callback.domain.gateway;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.FriendAttribution;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface AttributionGateway {
    Optional<Channel> channel(String key);
    boolean addFriend(String merchant, String channel, Instant addedAt);
    Optional<FriendAttribution> lockFriend(String merchant);
    boolean addMembership(String merchant, String groupId, Instant joinedAt);
    Set<String> waiting(String groupId);
    List<String> groupsWithPendingMembers(String status);
    boolean hasChannel(String groupId);
    boolean hasProfile(String merchant);
    void addProfileIfAbsent(String merchant, String name);
}
