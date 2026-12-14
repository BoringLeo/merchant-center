package cn.merchant.promoter.domain;

import java.util.Arrays;

public record Industry(String code, String name, String pitch, int version, boolean enabled, boolean deleted,
                       String staffIds, String groupId, long sequence, Welcome welcome,
                       boolean promotionRequired, Long promotionId) {
    public boolean available() {
        return enabled && !deleted && !staffIds.isBlank() && !pitch.isBlank()
                && (!promotionRequired || promotionId != null);
    }

    public void requireClaimable(Integer expectedVersion) {
        if (!enabled || deleted) throw unavailable();
        if (expectedVersion != null && expectedVersion != version)
            throw new Problem(409, "推广配置已更新，请核对最新话术后重新领码。", "PROMOTION_CHANGED");
        if (promotionRequired && promotionId == null) throw new Problem(404, "该行业尚未配置推广码。");
    }

    public String nextStaff() {
        var staff = Arrays.stream(staffIds.split(",")).map(String::trim).filter(s -> !s.isEmpty()).distinct().toList();
        if (staff.isEmpty()) throw new Problem(409, "该行业未配置接待客服。");
        return staff.get(Math.floorMod(sequence, staff.size()));
    }

    public static Problem unavailable() {
        return new Problem(404, "该行业当前不可用。");
    }
}
