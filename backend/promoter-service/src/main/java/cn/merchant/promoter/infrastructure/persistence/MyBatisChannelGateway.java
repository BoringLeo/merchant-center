package cn.merchant.promoter.infrastructure.persistence;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Welcome;
import cn.merchant.promoter.domain.gateway.ChannelGateway;
import cn.merchant.promoter.infrastructure.persistence.mapper.ChannelMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MyBatisChannelGateway implements ChannelGateway {
    private final ChannelMapper mapper;
    private final ObjectMapper json;
    private record Plan(List<Welcome.Staff> snapshots, Long promotionId) {}

    public MyBatisChannelGateway(ChannelMapper mapper, ObjectMapper json) {
        this.mapper = mapper;
        this.json = json;
    }

    private Plan plan(String value) {
        try {
            return json.readValue(value, Plan.class);
        } catch (JsonProcessingException invalid) {
            throw Channel.changed();
        }
    }

    private Optional<Channel> channel(ChannelMapper.ChannelRow row) {
        if (row == null) return Optional.empty();
        // Legacy codes have no child records. Their single staff_id stays valid for recovery.
        var members = row.plan() == null ? mapper.members(row.key())
                : plan(row.plan()).snapshots().stream().map(Welcome.Staff::id).toList();
        if (members.isEmpty() && !row.staffId().isBlank()) members = List.of(row.staffId());
        var saved = new Channel(row.key(), row.industryCode(), members, row.groupId(),
                row.version(), row.status(), row.configId());
        if (!saved.staffId().equals(row.staffId())) throw Channel.changed();
        return Optional.of(saved);
    }

    @Override public Optional<Channel> find(String key) {
        return channel(mapper.find(key));
    }

    @Override public boolean reserve(Channel channel, String promoter, String request,
                                 List<Welcome.Staff> snapshots, Long promotionId) {
        var single = snapshots.size() == 1 ? snapshots.get(0).welcome() : new Welcome("", "");
        // Only this insert precedes a new provider call. The unique state elects
        // one issuer across instances, and the plan survives process restarts.
        try {
            mapper.insert(channel, promoter, request, single, json.writeValueAsString(new Plan(snapshots, promotionId)));
            return true;
        } catch (DuplicateKeyException concurrent) {
            return false;
        } catch (JsonProcessingException invalid) {
            throw Welcome.invalid();
        }
    }

    @Override public void registerClaim(String promoter, String request, String key) {
        try {
            mapper.registerClaim(promoter, request, key);
        } catch (DuplicateKeyException concurrent) {
            if (!key.equals(mapper.claimedKey(promoter, request))) throw Channel.changed();
        }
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

    @Transactional
    @Override public boolean markReady(String key, String expectedState, String expectedConfig, String config) {
        var row = mapper.find(key);
        if (row == null || mapper.markReady(key, expectedState, expectedConfig, config, Channel.READY) != 1) return false;
        if (row.plan() != null) {
            var plan = plan(row.plan());
            mapper.insertStaff(key, plan.snapshots());
            if (plan.promotionId() != null) mapper.linkPromotion(key, plan.promotionId());
        }
        return true;
    }
}
