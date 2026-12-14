package cn.merchant.callback.infrastructure.persistence.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GroupWayMapper {
    record IndustryRow(int version, String image, int enabled, String staffIds, String groupId, String welcome) {}
    record ConfigRow(String state, String id, String image) {}

    IndustryRow industry(@Param("code") String code);
    ConfigRow config(@Param("key") String key);
    int reserve(@Param("key") String key, @Param("state") String state);
    int release(@Param("key") String key, @Param("state") String state);
    int attachId(@Param("key") String key, @Param("state") String state, @Param("id") String id);
    int attachImage(@Param("key") String key, @Param("id") String id, @Param("image") String image);
    int bind(@Param("code") String code, @Param("version") int version, @Param("staff") String staff,
             @Param("group") String group, @Param("previousImage") String previousImage, @Param("image") String image);
}
