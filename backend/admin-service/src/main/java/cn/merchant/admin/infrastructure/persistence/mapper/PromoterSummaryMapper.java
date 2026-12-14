package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.domain.gateway.PromoterSummaryGateway;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PromoterSummaryMapper extends PromoterSummaryGateway {
    Promoter find(@Param("id") String id);
    void toggle(@Param("id") String id, @Param("enabled") boolean enabled);
    List<ChannelInfo> channels(@Param("id") String id);
    List<FriendInfo> friends(@Param("id") String id);
    List<JoinInfo> joined(@Param("id") String id);
}
