package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.ChannelGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.ChannelMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisChannelGateway implements ChannelGateway {
    private final ChannelMapper mapper;

    public MyBatisChannelGateway(ChannelMapper mapper) {
        this.mapper = mapper;
    }

    private Optional<Channel> channel(ChannelMapper.ChannelRow row) {
        if (row == null) return Optional.empty();
        // Legacy codes have no child records. Their single staff_id stays valid for recovery.
        var members = mapper.members(row.key());
        if (members.isEmpty() && !row.staffId().isBlank()) members = List.of(row.staffId());
        var saved = new Channel(row.key(), row.industryCode(), members, row.groupId(),
                row.version(), row.status(), row.configId());
        if (!saved.staffId().equals(row.staffId())) throw Channel.changed();
        return Optional.of(saved);
    }

    @Override public Optional<Channel> find(String key) {
        return channel(mapper.find(key));
    }

    @Override public Optional<Channel> lockClaim(String promoter, String request) {
        return channel(mapper.lockClaim(promoter, request));
    }

    @Override public Optional<Channel> lockReusable(String promoter, String code, List<String> staff,
                                                    String groupId, int version) {
        return channel(mapper.lockReusable(promoter, code, staff, groupId, version));
    }

    @Override public void insert(Channel channel, String promoter, String request,
                                 List<Welcome.Staff> snapshots, Long promotionId) {
        var single = snapshots.size() == 1 ? snapshots.get(0).welcome() : new Welcome("", "");
        mapper.insert(channel, promoter, request, single);
        mapper.insertStaff(channel.key(), snapshots);
        if (promotionId != null) mapper.linkPromotion(channel.key(), promotionId);
    }

    @Override public void registerClaim(String promoter, String request, String key) {
        mapper.registerClaim(promoter, request, key);
    }

    @Override public boolean restart(String key) {
        return mapper.restart(key, Channel.RETRY, Channel.CREATING) == 1;
    }

    @Override public boolean pinConfig(String key, String config) {
        return mapper.pinConfig(key, Channel.CREATING, config) == 1;
    }

    @Override public boolean recordFailure(String key, String config, String state) {
        return mapper.recordFailure(key, Channel.CREATING, config, state) == 1;
    }

    @Override public boolean markReady(String key, String expectedState, String expectedConfig, String config) {
        return mapper.markReady(key, expectedState, expectedConfig, config, Channel.READY) == 1;
    }
}
