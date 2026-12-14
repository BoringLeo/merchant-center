package cn.merchant.callback.infrastructure.persistence.mapper;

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

    ChannelRow channel(@Param("key") String key);
    int addFriend(@Param("merchant") String merchant, @Param("channel") String channel, @Param("added") Instant added);
    FriendRow lockFriend(@Param("merchant") String merchant);
    int addMembership(@Param("merchant") String merchant, @Param("groupId") String groupId, @Param("joined") Instant joined);
    Set<String> waiting(@Param("groupId") String groupId);
    List<String> groupsWithPendingMembers(@Param("status") String status);
    long channelCount(@Param("groupId") String groupId);
    int profileCount(@Param("merchant") String merchant);
    int addProfile(@Param("merchant") String merchant, @Param("name") String name);
}
