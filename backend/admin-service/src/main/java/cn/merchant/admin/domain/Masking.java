package cn.merchant.admin.domain;

public final class Masking {
    private Masking() {}

    public static String mask(String id) {
        return "···" + id.substring(Math.max(0, id.length() - 6));
    }
}
