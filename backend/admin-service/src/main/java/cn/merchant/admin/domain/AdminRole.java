package cn.merchant.admin.domain;

import java.util.List;
import java.util.Set;

public record AdminRole(String code, String name, List<String> menus) {
    public static final String SUPER = "SUPER_ADMIN";
    public static final String OPERATOR = "OPERATOR";
    private static final Set<String> BUSINESS = Set.of("promoters", "industries", "promotions",
            "welcome", "overview", "conversions");
    private static final Set<String> PRIVILEGED = Set.of("accounts", "monitor", "events");

    // A grant may narrow a role's authority but cannot elevate an operator.
    public AdminRole {
        boolean elevated = SUPER.equals(code);
        menus = elevated || OPERATOR.equals(code)
                ? menus.stream().filter(key -> BUSINESS.contains(key) || elevated && PRIVILEGED.contains(key)).toList()
                : List.of();
    }

    public boolean assignable() {
        return !menus.isEmpty();
    }
}
