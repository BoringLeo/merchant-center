package cn.merchant.callback;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
class WecomEndpoint {
    private static final int MAX_ENVELOPE = 262144;
    private final CallbackSettings settings;
    private final EventInbox inbox;

    WecomEndpoint(CallbackSettings settings, EventInbox inbox) {
        this.settings = settings;
        this.inbox = inbox;
    }

    @GetMapping(value="/wecom/events", produces=MediaType.TEXT_PLAIN_VALUE)
    public String verify(@RequestParam("msg_signature") String signature, @RequestParam String timestamp,
                         @RequestParam String nonce, @RequestParam String echostr) {
        try {
            return settings.decrypt(signature, timestamp, nonce, echostr);
        } catch (IllegalArgumentException invalid) {
            throw rejected();
        }
    }

    @PostMapping(value="/wecom/events", produces=MediaType.TEXT_PLAIN_VALUE)
    public String receive(@RequestParam("msg_signature") String signature, @RequestParam String timestamp,
                          @RequestParam String nonce, HttpServletRequest request) throws IOException {
        byte[] bytes = request.getInputStream().readNBytes(MAX_ENVELOPE + 1);
        if (bytes.length > MAX_ENVELOPE) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        try {
            String cipher = WecomCrypto.fields(new String(bytes, StandardCharsets.UTF_8)).get("Encrypt");
            String plain = settings.decrypt(signature, timestamp, nonce, cipher);
            var fields = WecomCrypto.fields(plain);
            if ("event".equals(fields.get("MsgType")) && isSupported(fields.get("Event"))) {
                String kind = "change_external_chat".equals(fields.get("Event")) ? "group" : "contact";
                inbox.accept(Keys.hash("wecom-event", settings.corp, plain), kind, cipher, signature, timestamp, nonce);
            }
            return "";
        } catch (IllegalArgumentException invalid) {
            throw rejected();
        }
    }

    private static boolean isSupported(String event) {
        return "change_external_contact".equals(event) || "change_external_chat".equals(event);
    }

    private static ResponseStatusException rejected() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid callback");
    }
}
