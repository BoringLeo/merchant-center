package cn.merchant.callback.domain;

import java.time.Instant;

/** 以首次有效加友的渠道和时间为准，其他群或先入群后加友均不计。 */
public record FriendAttribution(String channelKey, String groupId, Instant addedAt) {
    public boolean accepts(String target, Instant joinedAt) {
        return target != null && !target.isBlank() && target.equals(groupId) && !joinedAt.isBefore(addedAt);
    }
}
