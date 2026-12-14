package cn.merchant.callback;

import cn.merchant.common.Telemetry;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.HashSet;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
class Attribution {
    record Channel(String key, String staff, String groupId, String text, String welcomeImage, boolean ready) {
        boolean hasGroup() { return groupId != null && !groupId.isBlank(); }
    }

    private final JdbcTemplate db;
    private final Telemetry log;

    Attribution(JdbcTemplate db, Telemetry log) {
        this.db = db;
        this.log = log;
    }

    Optional<Channel> channel(String key) {
        if (key == null || key.isBlank()) return Optional.empty();
        return db.query("""
                SELECT c.channel_key,c.staff_id,c.group_id,COALESCE(c.welcome_snapshot,i.welcome_text),
                       c.welcome_image_snapshot,c.provision_status
                  FROM mc_channel c JOIN mc_industry i ON i.code=c.industry_code
                 WHERE c.channel_key=?
                """, (r, n) -> new Channel(r.getString(1), r.getString(2), r.getString(3), r.getString(4),
                        r.getString(5), "READY".equals(r.getString(6))), key)
                .stream().findFirst();
    }

    boolean friend(String merchant, Channel channel, Instant added) {
        try {
            db.update("INSERT INTO mc_friend(merchant_key,channel_key,added_at) VALUES(?,?,?)",
                    merchant, channel.key(), Timestamp.from(added));
        } catch (DuplicateKeyException e) {
            return false;
        }
        log.log("friend.added", "INFO", channel.key(), "已记录渠道正式添加");
        return true;
    }

    boolean joined(String merchant, String target, Instant joined) {
        if (target == null || target.isBlank()) return false;
        try {
            int added = db.update("""
                    INSERT INTO mc_joined(merchant_key,group_id,joined_at)
                    SELECT f.merchant_key,c.group_id,? FROM mc_friend f
                    JOIN mc_channel c ON c.channel_key=f.channel_key
                    WHERE f.merchant_key=? AND c.group_id=? AND f.added_at<=?
                    """, Timestamp.from(joined), merchant, target, Timestamp.from(joined));
            if (added > 0) {
                String channel = db.queryForObject("SELECT channel_key FROM mc_friend WHERE merchant_key=?", String.class, merchant);
                log.log("group.joined", "INFO", channel, "已核实目标群成员");
            }
            return added == 1;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    Set<String> awaitingGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) return Set.of();
        return new HashSet<>(db.queryForList("""
            SELECT f.merchant_key FROM mc_friend f JOIN mc_channel c ON c.channel_key=f.channel_key
            LEFT JOIN mc_joined j ON j.merchant_key=f.merchant_key
            WHERE c.group_id=? AND j.merchant_key IS NULL
            """, String.class, groupId));
    }

    List<String> activeGroups() {
        return db.queryForList("""
                SELECT DISTINCT c.group_id FROM mc_channel c JOIN mc_friend f ON f.channel_key=c.channel_key
                LEFT JOIN mc_joined j ON j.merchant_key=f.merchant_key
                WHERE c.provision_status='READY' AND TRIM(c.group_id)<>'' AND j.merchant_key IS NULL
                """, String.class);
    }

    boolean trackedGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) return false;
        return Boolean.TRUE.equals(db.queryForObject("SELECT COUNT(*)>0 FROM mc_channel WHERE group_id=?", Boolean.class, groupId));
    }
}
