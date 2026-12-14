package cn.merchant.admin.application;

import cn.merchant.admin.domain.gateway.StaffRoster;
import cn.merchant.admin.domain.gateway.StaffRoster.Option;
import java.util.*;
import org.springframework.stereotype.Service;
import static cn.merchant.common.domain.BusinessException.invalid;

@Service
public class StaffDirectory {
    private final StaffRoster roster;

    public StaffDirectory(StaffRoster roster) {
        this.roster = roster;
    }

    public List<Option> options() {
        return roster.options();
    }

    public void validate(List<String> ids) {
        if (ids.isEmpty()) return;
        Set<String> eligible = new HashSet<>();
        for (Option option : options()) eligible.add(option.id());
        for (String id : ids) {
            if (!eligible.remove(id)) throw invalid("接待客服重复或已不可选，请刷新人员列表后重选");
        }
    }
}
