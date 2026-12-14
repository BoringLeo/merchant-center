package cn.merchant.callback.domain;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** 试点范围需显式给出。仅空字符串代表只采集客服，不采集客户群。 */
public record PilotScope(Set<String> staff, Set<String> groups) {
    public record Assignment(String staffIds, String groupId) {}

    public PilotScope {
        staff = Collections.unmodifiableSet(new TreeSet<>(staff));
        groups = Collections.unmodifiableSet(new TreeSet<>(groups));
    }

    public static PilotScope parse(String staff, String groups) {
        return new PilotScope(identifiers(staff), "".equals(groups) ? Set.of() : identifiers(groups));
    }

    public String fingerprint() {
        return Keys.hash("baseline-scope", String.join(",", staff), String.join(",", groups));
    }

    public void validate(List<Assignment> enabled) {
        Set<String> matchedStaff = new HashSet<>();
        Set<String> matchedGroups = new HashSet<>();
        for (var row : enabled) {
            String group = row.groupId();
            if (!group.isEmpty() && !groups.contains(group)) continue;
            for (String person : row.staffIds().split(",")) {
                if (staff.contains(person.trim())) {
                    matchedStaff.add(person.trim());
                    if (!group.isEmpty()) matchedGroups.add(group);
                }
            }
        }
        if (!matchedStaff.equals(staff) || !matchedGroups.equals(groups)) {
            throw new IllegalArgumentException("Selected staff and groups must belong to enabled pilot industries together");
        }
    }

    private static Set<String> identifiers(String csv) {
        if (csv == null || csv.isBlank()) throw new IllegalArgumentException("Explicit pilot staff and groups are required");
        Set<String> ids = new HashSet<>();
        for (String item : csv.split(",", -1)) {
            String id = item.trim();
            if (id.isEmpty()) throw new IllegalArgumentException("Empty identifier in pilot scope");
            ids.add(id);
        }
        return ids;
    }
}
