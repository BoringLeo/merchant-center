package cn.merchant.promoter.domain.gateway;

import cn.merchant.promoter.domain.Problem;
import java.util.List;

public interface WechatGateway {
    String appId();
    String authorizeUrl(String state);
    Identity exchange(String code);
    Contact createContact(String state, List<String> staff);
    Contact confirmedContact(String state, List<String> staff, String configId);

    static class SafeRetry extends Problem {
        public SafeRetry(int status, String message) { super(status, message); }
    }
    record Identity(String openId, String unionId, String displayName, String avatarUrl) {
        public Identity {
            if (unionId == null || unionId.isBlank()) {
                throw new Problem(403, "当前授权未返回 UnionID，请联系管理员核对开放平台绑定。");
            }
            if (openId == null || openId.isBlank() || openId.length() > 128 || unionId.length() > 128
                    || !openId.equals(openId.strip()) || !unionId.equals(unionId.strip())) {
                throw new Problem(502, "微信登录身份格式异常，请重新授权。");
            }
        }
        public Identity(String openId, String unionId, String displayName) {
            this(openId, unionId, displayName, null);
        }
    }
    record Contact(String configId, String qrUrl) {}
}
