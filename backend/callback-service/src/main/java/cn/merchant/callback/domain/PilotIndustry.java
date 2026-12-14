package cn.merchant.callback.domain;

/** 群活码仅允许给单客服、已启用且绑定指定客户群的行业使用。 */
public record PilotIndustry(int version, String image, boolean enabled, String staffIds,
                            String groupId, String welcome) {
    public boolean eligible(String staff, String group) {
        return enabled && staffIds.equals(staff) && groupId.equals(group)
                && !groupId.isBlank() && welcome != null && !welcome.isBlank();
    }

    public void checkImage(String uploaded) {
        if (!image.isBlank() && !image.equals(uploaded)) {
            throw new IllegalStateException("已有手工或其他群的图片，请先由运营核对，未覆盖。");
        }
    }
}
