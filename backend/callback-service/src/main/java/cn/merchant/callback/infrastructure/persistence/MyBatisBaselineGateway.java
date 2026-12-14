package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.PilotScope;
import cn.merchant.callback.domain.gateway.BaselineGateway;
import cn.merchant.callback.infrastructure.persistence.mapper.BaselineMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisBaselineGateway implements BaselineGateway {
    private static final int BATCH_SIZE = 500;
    private final BaselineMapper mapper;

    public MyBatisBaselineGateway(BaselineMapper mapper) { this.mapper = mapper; }

    @Override public Optional<Instant> frozenAt(String corp) { return Optional.ofNullable(mapper.frozenAt(corp)); }
    @Override public boolean hasFriend(String corp, String merchant) { return mapper.friendCount(corp, merchant) > 0; }
    @Override public boolean hasMember(String corp, String group, String merchant) {
        return mapper.memberCount(corp, group, merchant) > 0;
    }
    @Override public boolean hasScope(String corp, String kind, String key) { return mapper.scopeCount(corp, kind, key) > 0; }

    @Override public Header reserve(String corp, String fingerprint, Instant start) {
        mapper.reserve(corp, fingerprint, start);
        var row = mapper.lockHeader(corp);
        return new Header(row.scope(), row.frozen());
    }

    @Override public List<PilotScope.Assignment> lockAssignments() {
        return mapper.lockAssignments().stream()
                .map(row -> new PilotScope.Assignment(row.staffIds(), row.groupId())).toList();
    }

    @Override public void addScope(String corp, String kind, String key) { mapper.addScope(corp, kind, key); }
    @Override public void addFriends(String corp, Set<String> friends) {
        batches(friends, keys -> mapper.addFriends(corp, keys));
    }
    @Override public void addMembers(String corp, String group, Set<String> members) {
        batches(members, keys -> mapper.addMembers(corp, group, keys));
    }
    @Override public void freeze(String corp, Instant completed) {
        if (mapper.freeze(corp, completed) != 1) throw new IllegalStateException("Baseline already changed");
    }

    private static void batches(Set<String> values, Consumer<List<String>> insert) {
        var keys = List.copyOf(values);
        for (int from = 0; from < keys.size(); from += BATCH_SIZE) {
            insert.accept(keys.subList(from, Math.min(from + BATCH_SIZE, keys.size())));
        }
    }
}
