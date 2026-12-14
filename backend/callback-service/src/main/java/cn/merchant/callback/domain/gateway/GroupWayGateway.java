package cn.merchant.callback.domain.gateway;

import cn.merchant.callback.domain.PilotIndustry;
import java.util.Optional;

public interface GroupWayGateway {
    record Config(String state, String id, String image) {}

    Optional<PilotIndustry> industry(String code);
    Optional<Config> config(String key);
    boolean reserve(String key, String state);
    void release(String key, String state);
    void attachId(String key, String state, String id);
    void attachImage(String key, String id, String image);
    void bind(String code, PilotIndustry previous, String image);
}
