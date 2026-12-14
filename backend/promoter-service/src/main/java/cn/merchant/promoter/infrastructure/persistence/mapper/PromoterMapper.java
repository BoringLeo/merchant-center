package cn.merchant.promoter.infrastructure.persistence.mapper;

import cn.merchant.promoter.domain.Promoter;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PromoterMapper {
    Promoter find(@Param("id") String id);
    Promoter lockByUnionId(@Param("unionId") String unionId);
    Integer lockEnabled(@Param("id") String id);
    void register(@Param("id") String id, @Param("unionId") String unionId, @Param("name") String name);
    String lockBinding(@Param("app") byte[] app, @Param("open") byte[] open);
    int legacyOwners(@Param("id") String id, @Param("openId") String openId, @Param("open") byte[] open);
    void bind(@Param("app") byte[] app, @Param("open") byte[] open, @Param("id") String id);
    int loginColumnCount();
    void recordLogin(@Param("id") String id);
}
