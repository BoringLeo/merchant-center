package cn.merchant.callback.infrastructure.persistence.mapper;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface InboxMapper {
    record EventRow(String kind, String cipher, String signature, String timestamp, String nonce,
                    String groupId, int attempt, Instant received, String traceId) {
        @Override public String toString() { return "EventRow[redacted]"; }
    }

    int enqueue(@Param("key") String key, @Param("kind") String kind, @Param("cipher") String cipher,
                @Param("signature") String signature, @Param("timestamp") String timestamp, @Param("nonce") String nonce,
                @Param("now") Instant now, @Param("trace") String trace);
    int enqueueSnapshot(@Param("key") String key, @Param("groupId") String groupId, @Param("now") Instant now);
    int recover(@Param("now") Instant now);
    List<String> due(@Param("now") Instant now, @Param("kinds") List<String> kinds, @Param("limit") int limit);
    int claim(@Param("key") String key, @Param("now") Instant now, @Param("lease") Instant lease);
    EventRow read(@Param("key") String key);
    int complete(@Param("key") String key, @Param("attempt") int attempt, @Param("outcome") String outcome);
    int retry(@Param("key") String key, @Param("attempt") int attempt, @Param("next") Instant next);
    int fail(@Param("key") String key, @Param("attempt") int attempt);
    int reserveWelcome(@Param("key") String key, @Param("event") String event, @Param("now") Instant now);
    int recordWelcome(@Param("key") String key, @Param("outcome") String outcome);
    int expirePendingWelcomes(@Param("before") Instant before);
}
