package cn.merchant.admin.domain;

import static cn.merchant.common.domain.BusinessException.invalid;

public record ConversionFilter(ReportWindow window, String promoter, String industry, String staff, boolean history) {
    public ConversionFilter {
        promoter = dimension(promoter);
        industry = dimension(industry);
        staff = dimension(staff);
    }

    private static String dimension(String value) {
        if (value == null || value.isBlank()) return null;
        if (value.length() > 128) throw invalid("筛选值过长");
        return value;
    }
}
