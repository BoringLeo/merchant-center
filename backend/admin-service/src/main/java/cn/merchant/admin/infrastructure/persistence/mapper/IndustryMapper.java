package cn.merchant.admin.infrastructure.persistence.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface IndustryMapper {
    record Row(String code, String name, String pitch, String welcomeText, String welcomeImage,
               String staff, String groupId, boolean enabled, int version, long claimSequence,
               boolean channel, boolean promotion, boolean override, Integer staffCount, boolean groupDismissed) {}

    List<String> tables();
    List<Row> select(@Param("code") String code, @Param("deletions") boolean deletions,
                     @Param("promotion") boolean promotion, @Param("override") boolean override,
                     @Param("split") boolean split);
    Row lock(@Param("code") String code);
    String lockDeletion(@Param("code") String code);
    List<Row> lockVisible(@Param("deletions") boolean deletions);
    void create(@Param("code") String code, @Param("name") String name, @Param("pitch") String pitch,
                @Param("staff") String staff, @Param("enabled") boolean enabled);
    void rename(@Param("code") String code, @Param("replacement") String replacement);
    void updateMetadata(@Param("code") String code, @Param("name") String name, @Param("enabled") boolean enabled);
    int update(@Param("code") String code, @Param("name") String name, @Param("pitch") String pitch,
               @Param("staff") String staff, @Param("enabled") boolean enabled, @Param("version") int version);
    void setDefaults(@Param("code") String code, @Param("text") String text, @Param("groupId") String groupId,
                     @Param("image") String image, @Param("version") int version);
    void project(@Param("code") String code, @Param("pitch") String pitch, @Param("staff") String staff);
    void markDeleted(@Param("code") String code);
    void bumpVersion(@Param("code") String code);
}
