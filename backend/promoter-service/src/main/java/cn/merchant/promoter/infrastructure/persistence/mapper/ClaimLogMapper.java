package cn.merchant.promoter.infrastructure.persistence.mapper;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ClaimLogMapper {
    record Entry(String service, String event, String level, String trace, String entity, String detail, Instant at) {}
    void appendAll(@Param("entries") List<Entry> entries);
}
