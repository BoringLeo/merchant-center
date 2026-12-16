package cn.merchant.admin.infrastructure.persistence;

import cn.merchant.admin.domain.gateway.StaffRoster;
import cn.merchant.admin.infrastructure.persistence.mapper.StaffMapper;
import java.util.List;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Primary
public class MyBatisStaffRoster implements StaffRoster.Local {
    private final StaffMapper mapper;

    public MyBatisStaffRoster(StaffMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<Option> options() { return mapper.options(); }

    @Override
    public long activeCount(List<String> ids) { return ids.isEmpty() ? 0L : mapper.activeCount(ids); }

    // Readers see either the old roster or the whole replacement, even with multiple batches.
    @Override
    @Transactional
    public void replace(List<Option> members) {
        mapper.deactivate();
        for (int first = 0; first < members.size(); first += 500) {
            mapper.upsert(members.subList(first, Math.min(first + 500, members.size())));
        }
    }
}
