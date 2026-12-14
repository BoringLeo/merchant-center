package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.infrastructure.persistence.AdminAccountRow;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdminDirectoryMapper {
    record Grant(String code, String name, String menu) {}

    AdminAccountRow find(@Param("id") String id);
    List<AdminAccountRow> accounts();
    AdminAccountRow credential(@Param("id") String id);
    List<AdminAccountRow> loginCredentials(@Param("username") String username);
    int usernameCount(@Param("username") String username, @Param("exceptId") String exceptId);

    int insert(@Param("row") AdminAccountRow row);
    int saveProfile(@Param("row") AdminAccountRow row);
    int initializePassword(@Param("id") String id, @Param("version") long version,
                           @Param("username") String username, @Param("hash") String hash);
    int replacePassword(@Param("id") String id, @Param("version") long version, @Param("hash") String hash);
    int recordLogin(@Param("id") String id, @Param("version") long version, @Param("at") Instant at);
    List<Grant> grants(@Param("code") String code);
}
