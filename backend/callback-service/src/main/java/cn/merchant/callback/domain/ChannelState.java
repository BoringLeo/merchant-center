package cn.merchant.callback.domain;

import java.util.regex.Pattern;

/** 老码只有不透明的渠道键。新版还要校验地推和行业编号，不能只凭前缀认领渠道。 */
public record ChannelState(String key, String promoterNo, String industryNo) {
    private static final Pattern NUMBERED = Pattern.compile("([0-9]+)-([0-9]+)-[a-z0-9]{8}");

    public static ChannelState parse(String key) {
        var match = NUMBERED.matcher(key);
        if (!match.matches()) return new ChannelState(key, null, null);
        return new ChannelState(key, match.group(1), match.group(2));
    }
}
