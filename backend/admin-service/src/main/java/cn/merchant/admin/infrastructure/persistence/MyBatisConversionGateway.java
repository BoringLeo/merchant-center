package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.ConversionFilter;
import cn.merchant.admin.domain.gateway.ConversionGateway;
import cn.merchant.admin.infrastructure.persistence.mapper.ConversionMapper;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public class MyBatisConversionGateway implements ConversionGateway {
    private final ConversionMapper mapper;

    public MyBatisConversionGateway(ConversionMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Dimensions options() {
        return new Dimensions(mapper.promoters(), mapper.industries(), mapper.staff());
    }

    @Override
    public Totals totals(ConversionFilter filter) {
        return mapper.totals(filter);
    }

    @Override
    public List<Fact> records(ConversionFilter filter, String type, int offset, int limit) {
        return mapper.records(filter, type, offset, limit, mapper.profilesInstalled());
    }
}
