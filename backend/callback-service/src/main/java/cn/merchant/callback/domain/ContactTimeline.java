package cn.merchant.callback.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** 按企微动作时间重放单个商家与单个客服的关系。迟到的回调可以补齐较晚删除的来源。 */
public record ContactTimeline(String status, Instant changedAt, String channel, Instant addedAt,
                              boolean migrated, List<Correction> corrections) {
    public record Event(String key, String action, Instant at, String channel, String source) {}
    public record Correction(String key, String channel) {}

    public static ContactTimeline replay(List<Event> ordered) {
        String channel = null;
        Instant addedAt = null;
        String status = "UNKNOWN";
        var corrections = new ArrayList<Correction>();
        for (Event event : ordered) {
            if ("ADD".equals(event.action())) {
                // 未带 State 的重加只沿用展示归属。该次历史加友动作不补写任何推广来源。
                if (event.channel() != null) channel = event.channel();
                addedAt = event.at();
                status = "ACTIVE";
            } else {
                status = event.action();
                if (channel != null && !channel.equals(event.channel())) {
                    corrections.add(new Correction(event.key(), channel));
                }
            }
        }
        Event last = ordered.getLast();
        return new ContactTimeline(status, last.at(), channel, addedAt, "MIGRATION".equals(last.source()), corrections);
    }
}
