package cn.merchant.callback.domain.gateway;

import cn.merchant.callback.domain.PilotScope;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface BaselineGateway {
    record Header(String scope, Instant frozen) {}

    Optional<Instant> frozenAt(String corp);
    boolean hasFriend(String corp, String merchant);
    boolean hasMember(String corp, String group, String merchant);
    boolean hasScope(String corp, String kind, String key);
    Header reserve(String corp, String fingerprint, Instant start);
    List<PilotScope.Assignment> lockAssignments();
    void addScope(String corp, String kind, String key);
    void addFriends(String corp, Set<String> friends);
    void addMembers(String corp, String group, Set<String> members);
    void freeze(String corp, Instant completed);
}
