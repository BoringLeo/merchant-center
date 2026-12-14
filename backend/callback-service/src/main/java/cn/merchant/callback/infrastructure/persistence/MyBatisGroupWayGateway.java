package cn.merchant.callback.infrastructure.persistence;

import cn.merchant.callback.domain.PilotIndustry;
import cn.merchant.callback.domain.gateway.GroupWayGateway;
import cn.merchant.callback.infrastructure.persistence.mapper.GroupWayMapper;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisGroupWayGateway implements GroupWayGateway {
    private final GroupWayMapper mapper;

    public MyBatisGroupWayGateway(GroupWayMapper mapper) { this.mapper = mapper; }

    @Override public Optional<PilotIndustry> industry(String code) {
        return Optional.ofNullable(mapper.industry(code)).map(row -> new PilotIndustry(
                row.version(), row.image(), row.enabled() == 1, row.staffIds(), row.groupId(), row.welcome()));
    }
    @Override public Optional<Config> config(String key) {
        return Optional.ofNullable(mapper.config(key)).map(row -> new Config(row.state(), row.id(), row.image()));
    }
    @Override public boolean reserve(String key, String state) { return Inserts.once(() -> mapper.reserve(key, state)); }
    @Override public void release(String key, String state) { mapper.release(key, state); }
    @Override public void attachId(String key, String state, String id) { one(mapper.attachId(key, state, id)); }
    @Override public void attachImage(String key, String id, String image) { one(mapper.attachImage(key, id, image)); }
    @Override public void bind(String code, PilotIndustry previous, String image) {
        one(mapper.bind(code, previous.version(), previous.staffIds(), previous.groupId(), previous.image(), image));
    }

    private static void one(int count) {
        if (count != 1) throw new IllegalStateException("配置已变化，未覆盖，请重新核对。");
    }
}
