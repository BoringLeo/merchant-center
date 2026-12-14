package cn.merchant.callback.adapter.web;

import cn.merchant.callback.application.CallbackReceipt;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Profile({"production","local"})
@ConditionalOnProperty(name={"merchant.baseline.run","merchant.prepare-group-qr"}, havingValue="false", matchIfMissing=true)
public class WecomEndpoint {
    private static final int MAX_ENVELOPE = 262144;
    private final CallbackReceipt receipt;

    public WecomEndpoint(CallbackReceipt receipt) {
        this.receipt = receipt;
    }

    @GetMapping(value="/wecom/events", produces=MediaType.TEXT_PLAIN_VALUE)
    public String verify(@RequestParam("msg_signature") String signature, @RequestParam String timestamp,
                         @RequestParam String nonce, @RequestParam String echostr) {
        try {
            return receipt.verify(signature, timestamp, nonce, echostr);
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
            receipt.receive(signature, timestamp, nonce, new String(bytes, StandardCharsets.UTF_8));
            return "";
        } catch (IllegalArgumentException invalid) {
            throw rejected();
        }
    }

    private static ResponseStatusException rejected() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid callback");
    }
}
