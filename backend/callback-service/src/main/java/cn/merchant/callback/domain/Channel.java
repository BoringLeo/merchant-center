package cn.merchant.callback.domain;

import java.time.Instant;

/** 签发时的渠道快照。旧记录只有在欢迎语为 NULL 时才继承行业文案。 */
public record Channel(String key, String staff, String groupId, String text, String welcomeImage, String status) {
    public static Channel issued(String key, String staff, String groupId, String snapshot, String legacyText,
                                 String image, String status) {
        return new Channel(key, staff, groupId, snapshot == null ? legacyText : snapshot, image, status);
    }

    public boolean ready() { return "READY".equals(status); }
    public boolean hasGroup() { return groupId != null && !groupId.isBlank(); }

    /** 两个空串明确代表停用，不能被群素材的默认值重新启用。 */
    public Welcome planWelcome(Instant received, Instant created, Instant now, String fallback) {
        if ("".equals(text) && "".equals(welcomeImage)) return Welcome.skip("DISABLED");
        if (now.isAfter(received.plusSeconds(19)) || now.isAfter(created.plusSeconds(20))) {
            return Welcome.skip("EXPIRED");
        }
        String image = blank(welcomeImage) ? fallback : welcomeImage;
        if (blank(text) || (hasGroup() && blank(image))) return Welcome.skip("MISSING_MATERIAL");
        return new Welcome(null, text, hasGroup() ? image : null);
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    public record Welcome(String skipReason, String text, String image) {
        static Welcome skip(String reason) { return new Welcome(reason, null, null); }
    }
}
