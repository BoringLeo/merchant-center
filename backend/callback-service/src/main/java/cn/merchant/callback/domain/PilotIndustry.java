package cn.merchant.callback.domain;

import java.util.Arrays;

/** 客户群素材属于行业，可由其任一已配置的客服发起核对。 */
public record PilotIndustry(int version, String image, boolean enabled, String staffIds,
                            String groupId, String welcome) {
    public boolean eligible(String staff, String group) {
        return enabled && groupId.equals(group) && !groupId.isBlank() && welcome != null && !welcome.isBlank()
                && staff != null && !staff.isBlank()
                && Arrays.stream(staffIds.split(",")).map(String::trim).anyMatch(staff::equals);
    }

    public void checkImage(String uploaded) {
        if (!image.isBlank() && !image.equals(uploaded)) {
            throw new IllegalStateException("已有手工或其他群的图片，请先由运营核对，未覆盖。");
        }
    }
}
