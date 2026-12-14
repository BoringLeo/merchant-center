package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.gateway.PerformanceGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.PerformanceMapper;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisPerformanceGateway implements PerformanceGateway {
    private final PerformanceMapper mapper;

    public MyBatisPerformanceGateway(PerformanceMapper mapper) {
        this.mapper = mapper;
    }

    @Override public Summary summary(String owner, Instant start, Instant end) {
        return mapper.summary(owner, start, end);
    }

    @Override public long count(Scope scope) {
        return withProfiles(enabled -> mapper.count(scope, enabled));
    }

    @Override public List<String> keysAt(Scope scope, Instant at) {
        return withProfiles(enabled -> mapper.keysAt(scope, enabled, at));
    }

    @Override public List<Detail> list(Scope scope, Anchor anchor, int limit, int offset) {
        return withProfiles(enabled -> mapper.list(scope, enabled, anchor, limit, offset));
    }

    private <T> T withProfiles(Function<Boolean, T> read) {
        try {
            return read.apply(true);
        } catch (BadSqlGrammarException failure) {
            if (!"42S02".equals(failure.getSQLException().getSQLState())) throw failure;
            return read.apply(false);
        }
    }
}
