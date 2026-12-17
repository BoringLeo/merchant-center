package cn.merchant.callback.domain.gateway;

import cn.merchant.callback.domain.Channel;
import cn.merchant.callback.domain.ContactChange;
import cn.merchant.callback.domain.FriendAttribution;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface AttributionGateway {
    Optional<Channel> channel(String key, String staff);
    boolean addFriend(String merchant, Channel channel, Instant addedAt);
    void recordContact(String merchant, String staff, ContactChange change, Instant at, String channel);
    boolean restoreContact(String merchant, String staff, Instant at);
    boolean wasDeleted(String merchant, String staff, Instant at);
    Optional<FriendAttribution> lockFriend(String merchant, String groupId, Instant joinedAt);
    boolean addMembership(String merchant, FriendAttribution friend, Instant joinedAt);
    Map<String, Instant> watchedMembers(String groupId);
    List<String> groupsWithPendingMembers(String status);
    boolean hasChannel(String groupId);
    boolean dismissed(String groupId);
    boolean beginSnapshot(String groupId, Instant requestedAt);
    void reconcile(String groupId, Set<String> current, Instant requestedAt);
    void dismiss(String groupId, Instant at);
    boolean hasProfile(String merchant);
    void addProfileIfAbsent(String merchant, String name);
}
