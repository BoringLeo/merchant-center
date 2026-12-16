package cn.merchant.admin.infrastructure.persistence.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PromotionMapper {
    record Row(long id, String industryCode, String pitch, String defaultFor, int version, byte[] member, long friends, String name) {}
    record Member(byte[] id, int position) {}

    final class Insert {
        public Long id;
        public final String code, pitch, defaultFor;

        public Insert(String code, String pitch, String defaultFor) {
            this.code = code;
            this.pitch = pitch;
            this.defaultFor = defaultFor;
        }
    }

    int tableCount();
    List<byte[]> staff(@Param("code") String code);
    List<Row> select(@Param("id") Long id);
    Long lockDefault(@Param("code") String code);
    void create(Insert row);
    void update(@Param("id") long id, @Param("pitch") String pitch);
    void deleteStaff(@Param("id") long id);
    void addStaff(@Param("id") long id, @Param("people") List<Member> people);
    void unsetDefault(@Param("code") String code);
    void setDefault(@Param("id") long id);
    long countOthers(@Param("code") String code, @Param("id") long id);
    void markDeleted(@Param("id") long id);
}
