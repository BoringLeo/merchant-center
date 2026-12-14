package cn.merchant.admin.domain.gateway;

import java.util.List;

public interface StaffRoster {
    record Option(String id, String name) {}
    List<Option> options();
}
