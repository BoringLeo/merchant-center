package cn.merchant.admin.domain;

import cn.merchant.common.domain.BusinessException;
import static cn.merchant.common.domain.BusinessException.invalid;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;

public record Industry(String code, String name, String pitch, String welcomeText, String welcomeImage,
                       List<String> staffIds, String groupId, boolean enabled, int version,
                       int staffCount, String codeLockReason, boolean groupDismissed) {

    public record Settings(String name, String pitch, List<String> people, boolean enabled) {
        public String staff() { return String.join(",", people); }
    }

    public record WelcomeDefaults(String text, String group, String image) {}

    // Historical configurations remain references even after soft deletion.
    public record References(long claimSequence, boolean channel, boolean promotion, boolean override) {
        public String lockReason(String staff, String pitch, String group, String text, String image) {
            if (claimSequence > 0 || channel) return "已有领码渠道，无法修改行业编码。";
            if (promotion) return "已关联推广码配置（含历史配置），无法修改行业编码。";
            if (override) return "已关联客服专属话术，无法修改行业编码。";
            if (!staff.isBlank() || !pitch.isBlank()) return "已配置接待客服或推广话术，无法修改行业编码。";
            if (!group.isBlank() || !text.isBlank() || !image.isBlank()) return "已配置客户群或欢迎消息，无法修改行业编码。";
            return "";
        }
    }

    public void checkVersion(Integer expected) {
        if (expected != null && version != expected)
            throw new BusinessException(409, "此行业配置已更新，请刷新后重试");
    }

    public void requireDisabled() {
        if (enabled) throw new BusinessException(409, "请先停用该行业，再删除");
    }

    public WelcomeDefaults defaults(String newText, String newGroup, String newImage) {
        String text = newText == null ? welcomeText : clean(newText, "默认欢迎语", 1000, false);
        String group = newGroup == null ? groupId : clean(newGroup, "客户群 ID", 128, false);
        if (invalidId(group)) throw invalid("客户群 ID 不能包含空白或逗号");
        String image = newImage == null ? (group.equals(groupId) ? welcomeImage : "") : validateImage(newImage);
        if (group.isEmpty() && !image.isEmpty()) throw invalid("配置群码素材前请选择目标群");
        if (!group.equals(groupId) && !image.isEmpty() && image.equals(welcomeImage))
            throw invalid("切换目标群后请更换或清空原群码素材");
        return new WelcomeDefaults(text, group, image);
    }

    public static String normalizeCode(String raw,boolean split) {
        String supplied = clean(raw,"行业编码",32,true);
        if (!supplied.matches(split ? "[A-Za-z][A-Za-z0-9_-]{0,31}" : "[A-Za-z][A-Za-z0-9_]{0,31}"))
            throw invalid("行业编码须以英文字母开头，仅可包含英文字母、数字、下划线" + (split ? "和连字符" : ""));
        return supplied.toUpperCase(Locale.ROOT);
    }

    public static List<String> cleanStaff(List<String> ids, boolean required) {
        List<String> people = ids==null ? List.of() : ids;
        Set<String> unique = new LinkedHashSet<>();
        for (String value : people) {
            String id = clean(value,"客服 ID",64,true);
            if (invalidId(id)) throw invalid("单个接待客服 ID 不能包含空白或逗号");
            if (!unique.add(id)) throw invalid("接待客服 ID 重复");
        }
        if (unique.size() > 100) throw invalid("每个推广码最多绑定 100 名客服");
        String staff = String.join(",",unique);
        if (staff.length()>1000) throw invalid("客服 ID 列表过长");
        if (required && unique.isEmpty()) throw invalid("请选择接待客服");
        return List.copyOf(unique);
    }

    private static boolean invalidId(String id) {
        return id.matches("(?sU).*[\\s,，].*");
    }

    private static String validateImage(String supplied) {
        if (supplied == null) return null; // Older clients omit this field on unrelated edits.
        String image = clean(supplied, "欢迎消息群码素材", 1600, false);
        if (image.isEmpty()) return image;
        if (image.length()<=518 && image.matches("media:[A-Za-z0-9_\\-]+")) return image;
        try {
            URI uri = new URI(image);
            String host=uri.getHost()==null?"":uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getPort()==-1 && uri.getPath()!=null && uri.getPath().length()>1
                    && (host.endsWith(".qpic.cn") || host.equals("wwcdn.weixin.qq.com"))
                    && uri.getRawUserInfo() == null && uri.getRawFragment() == null) return image;
        } catch (URISyntaxException ignored) {
            // The same field-level error applies to malformed URLs and media identifiers.
        }
        throw invalid("请填写企业上传素材的 HTTPS 地址或 media:素材ID，留空沿用客户群映射");
    }

    public static String clean(String raw, String label, int max, boolean required) {
        String value = raw==null ? "" : raw.replaceAll("(?U)^\\s+|\\s+$","");
        if (required && value.isEmpty()) throw invalid("请填写"+label);
        if (value.length()>max) throw invalid(label+"过长");
        return value;
    }
}
