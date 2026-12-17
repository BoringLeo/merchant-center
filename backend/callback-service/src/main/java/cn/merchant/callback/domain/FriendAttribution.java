package cn.merchant.callback.domain;

import java.time.Instant;

/** 入群只能匹配该客户入群之前、确实指向目标群的渠道。 */
public record FriendAttribution(String channelKey, String staffId, String groupId, Instant addedAt) {
    public boolean accepts(String target, Instant joinedAt) {
        return target != null && !target.isBlank() && target.equals(groupId) && !joinedAt.isBefore(addedAt);
    }
}
