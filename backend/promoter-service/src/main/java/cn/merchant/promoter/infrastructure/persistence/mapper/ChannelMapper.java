package cn.merchant.promoter.infrastructure.persistence.mapper;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Welcome;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ChannelMapper {
    Channel find(@Param("key") String key);
    Channel lockClaim(@Param("promoter") String promoter, @Param("request") String request);
    Channel lockReusable(@Param("promoter") String promoter, @Param("code") String code, @Param("staff") String staff,
                         @Param("groupId") String groupId, @Param("version") int version);
    void insert(@Param("channel") Channel channel, @Param("promoter") String promoter,
                @Param("request") String request, @Param("welcome") Welcome welcome);
    void linkPromotion(@Param("key") String key, @Param("promotion") long promotion);
    void registerClaim(@Param("promoter") String promoter, @Param("request") String request, @Param("key") String key);
    int restart(@Param("key") String key, @Param("before") String before, @Param("after") String after);
    int pinConfig(@Param("key") String key, @Param("state") String state, @Param("config") String config);
    int recordFailure(@Param("key") String key, @Param("before") String before, @Param("config") String config,
                      @Param("after") String after);
    int markReady(@Param("key") String key, @Param("before") String before, @Param("expectedConfig") String expectedConfig,
                  @Param("config") String config, @Param("after") String after);
}
