package cn.merchant.admin.infrastructure.persistence.mapper;

import cn.merchant.admin.domain.gateway.StaffRoster.Option;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface StaffMapper {
    List<Option> options();
    long activeCount(@Param("ids") List<String> ids);
    void deactivate();
    void upsert(@Param("staff") List<Option> staff);
}
