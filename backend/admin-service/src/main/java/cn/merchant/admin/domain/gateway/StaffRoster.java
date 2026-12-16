package cn.merchant.admin.domain.gateway;

import java.util.List;

public interface StaffRoster {
    record Option(String id, String name) {}
    List<Option> options();

    default long activeCount(List<String> ids) {
        return options().stream().map(Option::id).filter(ids::contains).distinct().count();
    }

    interface Local extends StaffRoster {
        void replace(List<Option> members);
    }

    interface Remote extends StaffRoster {
        boolean configured();
    }
}
