package cn.merchant.callback.application;

import cn.merchant.callback.domain.Keys;
import cn.merchant.callback.domain.gateway.CallbackCodec;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class CallbackReceipt {
    private final CallbackCodec codec;
    private final EventInbox inbox;

    public CallbackReceipt(CallbackCodec codec, EventInbox inbox) {
        this.codec = codec;
        this.inbox = inbox;
    }

    public String verify(String signature, String timestamp, String nonce, String echo) {
        return codec.decrypt(signature, timestamp, nonce, echo);
    }

    public void receive(String signature, String timestamp, String nonce, String envelope) {
        String cipher = codec.fields(envelope).get("Encrypt");
        String plain = codec.decrypt(signature, timestamp, nonce, cipher);
        var fields = codec.fields(plain);
        if (!"event".equals(fields.get("MsgType"))) return;
        String kind = switch (fields.getOrDefault("Event", "")) {
            case "change_external_chat" -> "group";
            case "change_external_contact" -> "contact";
            default -> null;
        };
        if (kind != null) {
            String key = Keys.hash("wecom-event", codec.corp(), plain);
            inbox.accept(key, kind, cipher, signature, timestamp, nonce);
        }
    }
}
