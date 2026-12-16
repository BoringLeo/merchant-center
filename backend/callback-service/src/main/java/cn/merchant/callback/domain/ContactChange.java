package cn.merchant.callback.domain;

/** 同一商家可以同时添加多个客服，删除仅影响回调指明的那一对。 */
public enum ContactChange {
    ACTIVE, STAFF_DELETED, CUSTOMER_DELETED;

    public static ContactChange from(String changeType) {
        return switch (changeType) {
            case "add_external_contact" -> ACTIVE;
            case "del_external_contact" -> STAFF_DELETED;
            case "del_follow_user" -> CUSTOMER_DELETED;
            default -> null;
        };
    }
}
