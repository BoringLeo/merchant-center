package cn.merchant.callback.domain.gateway;

import java.util.Map;

public interface CallbackCodec {
    String corp();
    String groupImage(String groupId);
    String decrypt(String signature, String timestamp, String nonce, String cipher);
    Map<String,String> fields(String xml);
}
