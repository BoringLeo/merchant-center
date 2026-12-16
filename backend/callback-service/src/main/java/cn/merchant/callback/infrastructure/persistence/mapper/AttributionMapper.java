package cn.merchant.callback.infrastructure.persistence.mapper;

import cn.merchant.callback.domain.ContactChange;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AttributionMapper {
    record ChannelRow(String key, String staff, String groupId, String snapshot, String legacyText,
                      String image, String status) {}
    record FriendRow(String channelKey, String groupId, Instant addedAt) {}

    ChannelRow channel(@Param("key") String key, @Param("staff") String staff);
    int addFriend(@Param("merchant") String merchant, @Param("channel") String channel, @Param("added") Instant added);
    int addFriendStaff(@Param("merchant") String merchant, @Param("staff") String staff);
    void recordContact(@Param("merchant") String merchant, @Param("staff") String staff,
                       @Param("change") ContactChange change, @Param("at") Instant at);
    int restoreContact(@Param("merchant") String merchant, @Param("staff") String staff, @Param("at") Instant at);
    boolean wasDeleted(@Param("merchant") String merchant, @Param("staff") String staff, @Param("at") Instant at);
    FriendRow lockFriend(@Param("merchant") String merchant);
    int addMembership(@Param("merchant") String merchant, @Param("groupId") String groupId, @Param("joined") Instant joined);
    void addJoinedRelation(@Param("merchant") String merchant, @Param("groupId") String groupId, @Param("joined") Instant joined);
    Set<String> waiting(@Param("groupId") String groupId);
    List<String> groupsWithPendingMembers(@Param("status") String status);
    long channelCount(@Param("groupId") String groupId);
    boolean dismissed(@Param("groupId") String groupId);
    void reserveGroup(@Param("groupId") String groupId);
    int beginSnapshot(@Param("groupId") String groupId, @Param("requestedAt") Instant requestedAt);
    void reconcile(@Param("groupId") String groupId, @Param("current") Set<String> current,
                   @Param("requestedAt") Instant requestedAt);
    int dismiss(@Param("groupId") String groupId, @Param("at") Instant at);
    void dismissMembers(@Param("groupId") String groupId, @Param("at") Instant at);
    int profileCount(@Param("merchant") String merchant);
    int addProfile(@Param("merchant") String merchant, @Param("name") String name);
}
