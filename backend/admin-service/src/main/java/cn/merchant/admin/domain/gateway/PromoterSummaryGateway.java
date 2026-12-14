package cn.merchant.admin.domain.gateway;

import java.time.Instant;
import java.util.List;

public interface PromoterSummaryGateway {
    record Promoter(String id, String name, boolean enabled, long claims, long channels, long friends, long joined) {}
    record ChannelInfo(String key, String industry, String staff, String groupId, Instant createdAt) {}
    record FriendInfo(String key, String channel, Instant addedAt) {}
    record JoinInfo(String key, String groupId, Instant joinedAt) {}

    List<Promoter> list();
    Promoter find(String id);
    void toggle(String id, boolean enabled);
    List<ChannelInfo> channels(String id);
    List<FriendInfo> friends(String id);
    List<JoinInfo> joined(String id);
}
