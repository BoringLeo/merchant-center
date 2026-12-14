package cn.merchant.promoter.domain.gateway;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Welcome;
import java.util.Optional;

public interface ChannelGateway {
    Optional<Channel> find(String key);
    Optional<Channel> lockClaim(String promoter, String request);
    Optional<Channel> lockReusable(String promoter, String code, String staff, String groupId, int version);
    void insert(Channel channel, String promoter, String request, Welcome welcome, Long promotionId);
    void registerClaim(String promoter, String request, String key);
    boolean restart(String key);
    boolean pinConfig(String key, String config);
    boolean recordFailure(String key, String config, String state);
    boolean markReady(String key, String expectedState, String expectedConfig, String config);
}
