package cn.merchant.promoter.domain;

public record Promoter(String id, String name, int enabled, String unionId, String legacyOpenId) {
    public void requireActive() {
        if (enabled != 1) throw new Problem(403, "当前地推账号已停用。");
    }

    public void requireIdentity(String requestedUnionId) {
        // Fail closed even if the existing database uses a case-insensitive collation.
        if (!requestedUnionId.equals(unionId)) throw bindingConflict();
        rejectReserved(legacyOpenId);
        requireActive();
    }

    public static void rejectReserved(String openId) {
        if (openId != null && (openId.startsWith("wecom-pilot:") || openId.startsWith("demo-open-")))
            throw new Problem(403, "该历史身份不可用于网页登录。");
    }

    public static Problem bindingConflict() {
        return new Problem(409, "微信身份绑定冲突，请联系管理员。");
    }
}
