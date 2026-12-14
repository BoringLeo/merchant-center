package cn.merchant.callback.infrastructure.persistence.mapper;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BaselineMapper {
    record HeaderRow(String scope, Instant frozen) {}
    record AssignmentRow(String staffIds, String groupId) {}

    Instant frozenAt(@Param("corp") String corp);
    int friendCount(@Param("corp") String corp, @Param("merchant") String merchant);
    int memberCount(@Param("corp") String corp, @Param("group") String group, @Param("merchant") String merchant);
    int scopeCount(@Param("corp") String corp, @Param("kind") String kind, @Param("key") String key);
    int reserve(@Param("corp") String corp, @Param("fingerprint") String fingerprint, @Param("start") Instant start);
    HeaderRow lockHeader(@Param("corp") String corp);
    List<AssignmentRow> lockAssignments();
    int addScope(@Param("corp") String corp, @Param("kind") String kind, @Param("key") String key);
    int addFriends(@Param("corp") String corp, @Param("keys") List<String> keys);
    int addMembers(@Param("corp") String corp, @Param("group") String group, @Param("keys") List<String> keys);
    int freeze(@Param("corp") String corp, @Param("completed") Instant completed);
}
