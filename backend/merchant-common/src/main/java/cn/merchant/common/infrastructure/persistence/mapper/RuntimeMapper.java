package cn.merchant.common.infrastructure.persistence.mapper;

import cn.merchant.common.application.OperationalLog;
import cn.merchant.common.application.SchemaProbe;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface RuntimeMapper extends OperationalLog, SchemaProbe {
    @Override
    void append(@Param("service") String service, @Param("event") String event,
                @Param("level") String level, @Param("trace") String trace,
                @Param("entity") String entity, @Param("detail") String detail);

    @Override
    long industryCount();
}
