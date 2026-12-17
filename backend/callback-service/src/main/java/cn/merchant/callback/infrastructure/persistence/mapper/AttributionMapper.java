package cn.merchant.callback.infrastructure.persistence.mapper;

import cn.merchant.callback.domain.ChannelState;
import cn.merchant.callback.domain.ContactTimeline;
import cn.merchant.callback.domain.FriendAttribution;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AttributionMapper {
    record ChannelRow(String key, String staff, String groupId, String snapshot, String legacyText,
                      String image, String status) {}
    record LateJoin(String groupId, Instant at, String channel, String staff) {}
    record WatchRow(String merchant, Instant joinedAt) {}

    ChannelRow channel(@Param("state") ChannelState state, @Param("staff") String staff);
    int addFriend(@Param("merchant") String merchant, @Param("channel") String channel, @Param("added") Instant added);
    int addFriendStaff(@Param("merchant") String merchant, @Param("staff") String staff);
    void reserveContact(@Param("merchant") String merchant, @Param("staff") String staff, @Param("at") Instant at);
    boolean knownContact(@Param("merchant") String merchant, @Param("staff") String staff);
    void appendEvent(@Param("key") String key, @Param("merchant") String merchant, @Param("staff") String staff,
                     @Param("action") String action, @Param("at") Instant at, @Param("channel") String channel,
                     @Param("groupId") String groupId, @Param("source") String source);
    List<ContactTimeline.Event> contactEvents(@Param("merchant") String merchant, @Param("staff") String staff);
    void correctDeletion(ContactTimeline.Correction correction);
    void projectContact(@Param("merchant") String merchant, @Param("staff") String staff,
                        @Param("timeline") ContactTimeline timeline);
    boolean wasDeleted(@Param("merchant") String merchant, @Param("staff") String staff, @Param("at") Instant at);
    FriendAttribution lockFriend(@Param("merchant") String merchant, @Param("groupId") String groupId,
                                 @Param("joined") Instant joined);
    int addMembership(@Param("merchant") String merchant, @Param("groupId") String groupId, @Param("joined") Instant joined);
    void addJoinedRelation(@Param("merchant") String merchant, @Param("friend") FriendAttribution friend,
                           @Param("joined") Instant joined);
    List<LateJoin> lateJoins(@Param("merchant") String merchant,@Param("channel") String channel,@Param("at") Instant at);
    void correctMembership(@Param("merchant") String merchant, @Param("join") LateJoin join);
    void correctGroupEvents(@Param("merchant") String merchant, @Param("join") LateJoin join);
    List<WatchRow> watchedMembers(@Param("groupId") String groupId);
    List<String> groupsWithPendingMembers(@Param("status") String status);
    long channelCount(@Param("groupId") String groupId);
    boolean dismissed(@Param("groupId") String groupId);
    void reserveGroup(@Param("groupId") String groupId);
    int beginSnapshot(@Param("groupId") String groupId, @Param("requestedAt") Instant requestedAt);
    void recordExits(@Param("groupId") String groupId, @Param("current") Set<String> current,
                     @Param("action") String action, @Param("at") Instant at);
    void updateExits(@Param("groupId") String groupId, @Param("current") Set<String> current,
                     @Param("action") String action, @Param("at") Instant at);
    int dismiss(@Param("groupId") String groupId, @Param("at") Instant at);
    int profileCount(@Param("merchant") String merchant);
    int addProfile(@Param("merchant") String merchant, @Param("name") String name);
}
