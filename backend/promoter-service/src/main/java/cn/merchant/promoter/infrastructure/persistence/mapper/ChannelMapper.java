package cn.merchant.promoter.infrastructure.persistence.mapper;

import cn.merchant.promoter.domain.Channel;
import cn.merchant.promoter.domain.Welcome;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ChannelMapper {
    record ChannelRow(String key, String industryCode, String staffId, String groupId,
                      int version, String status, String configId) {}

    ChannelRow find(@Param("key") String key);
    ChannelRow lockClaim(@Param("promoter") String promoter, @Param("request") String request);
    ChannelRow lockReusable(@Param("promoter") String promoter, @Param("code") String code,
                            @Param("staff") List<String> staff, @Param("groupId") String groupId,
                            @Param("version") int version);
    List<String> members(@Param("key") String key);
    void insertStaff(@Param("key") String key, @Param("snapshots") List<Welcome.Staff> snapshots);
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
