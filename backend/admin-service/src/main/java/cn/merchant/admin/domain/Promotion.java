package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import java.util.List;
import java.util.Map;
import java.util.Locale;

public record Promotion(String id, String code, String industryCode, List<String> staffIds, String pitch,
                        long friends, boolean isDefault, int version, Map<String,String> staffNames) {
    public static String displayCode(long id) { return String.format(Locale.ROOT, "QR-IND-%03d", id); }

    public void checkVersion(Integer expected) {
        if (expected == null || expected < 1) throw BusinessException.invalid("缺少有效的推广配置版本");
        if (version != expected) throw new BusinessException(409, "推广配置已更新，请刷新后重试");
    }

    public void checkParent(String code) {
        if (code != null && !industryCode.equals(code)) throw BusinessException.invalid("推广配置不能更换所属行业");
    }

    public void ensureDeletable(boolean hasAlternatives) {
        if (isDefault && hasAlternatives) throw new BusinessException(409, "请先将本行业另一条配置设为默认");
    }
}
