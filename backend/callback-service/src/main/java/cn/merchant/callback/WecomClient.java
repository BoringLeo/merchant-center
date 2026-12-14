package cn.merchant.callback;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Outbound calls for the single, customer-owned WeCom application. */
@Component
public class WecomClient {
    private static final String BASE = "https://qyapi.weixin.qq.com/cgi-bin/";
    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final Duration CALL_BUDGET = Duration.ofSeconds(7);

    private final Environment env;
    private final ObjectMapper json;
    @FunctionalInterface
    interface Exchange {
        CompletableFuture<HttpResponse<byte[]>> send(HttpRequest request, HttpResponse.BodyHandler<byte[]> handler);
    }

    private final Exchange http;
    private String token = "";
    private long validUntilNanos;

    @Autowired
    public WecomClient(Environment env, ObjectMapper json) {
        this(env, json, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()::sendAsync);
    }

    WecomClient(Environment env, ObjectMapper json, Exchange http) {
        this.env = env;
        this.json = json;
        this.http = http;
    }

    public record Member(String userId, long joinedEpoch) { }

    /** No raw upstream message, URI, credentials or customer identifier crosses this boundary. */
    public static final class ApiFailure extends RuntimeException {
        private final Integer errorCode;
        private final boolean uncertain;

        private ApiFailure(String reason, Integer errorCode, boolean uncertain) {
            super(reason);
            this.errorCode = errorCode;
            this.uncertain = uncertain;
        }

        public Integer errorCode() { return errorCode; }
        public boolean uncertain() { return uncertain; }
        boolean configurationError() {
            if (errorCode == null) return "WECOM_CREDENTIALS_MISSING".equals(getMessage());
            return switch (errorCode) {
                case 48002, 60011, 60020 -> true;
                default -> false;
            };
        }
    }

    private ObjectNode welcomeRequest(String welcomeCode, String text) {
        if (blank(welcomeCode) || blank(text)) throw failed("WELCOME_CONFIGURATION_MISSING", false);
        ObjectNode request = json.createObjectNode().put("welcome_code", welcomeCode);
        request.putObject("text").put("content", text);
        return request;
    }

    void sendTextWelcome(String welcomeCode, String text) {
        authorized("externalcontact/send_welcome_msg", welcomeRequest(welcomeCode, text), true);
    }

    /**
     * The image must be the current group QR pre-uploaded using this tenant's
     * uploadimg API, or "media:" followed by a still-valid image media_id.
     */
    public void sendWelcome(String welcomeCode, String text, String groupQrUrl) {
        if (blank(groupQrUrl)) throw failed("WELCOME_CONFIGURATION_MISSING", false);
        ObjectNode request = welcomeRequest(welcomeCode, text);
        ObjectNode attachment = request.putArray("attachments").addObject();
        attachment.put("msgtype", "image");
        ObjectNode image = attachment.putObject("image");
        if (groupQrUrl.startsWith("media:")) {
            String id = groupQrUrl.substring(6);
            if (blank(id) || id.length() > 512 || id.chars().anyMatch(Character::isWhitespace)) {
                throw failed("WELCOME_MEDIA_INVALID", false);
            }
            image.put("media_id", id);
        } else {
            image.put("pic_url", imageUrl(groupQrUrl));
        }
        authorized("externalcontact/send_welcome_msg", request, true);
    }

    cn.merchant.common.GroupJoinWay groupJoinWays() {
        return new cn.merchant.common.GroupJoinWay(this::authorized);
    }

    String transferGroupImage(String url) {
        return imageUrl(new GroupImageTransfer(http, json).upload(url,
                accessToken(System.nanoTime() + CALL_BUDGET.toNanos())));
    }

    public List<Member> members(String groupId) {
        if (blank(groupId)) throw failed("GROUP_ID_MISSING", false);
        ObjectNode body = json.createObjectNode().put("chat_id", groupId).put("need_name", 0);
        JsonNode group = authorized("externalcontact/groupchat/get", body, false).path("group_chat");
        JsonNode members = group.path("member_list");
        if (!groupId.equals(group.path("chat_id").asText()) || !members.isArray()) {
            throw failed("GROUP_RESPONSE_INVALID", false);
        }
        List<Member> external = new ArrayList<>();
        for (JsonNode entry : members) {
            // Missing member types cannot be treated as staff: that would freeze an incomplete baseline.
            String type = entry.path("type").asText("");
            if ("1".equals(type)) continue;
            String id = entry.path("userid").textValue();
            String time = entry.path("join_time").asText("");
            if (!"2".equals(type) || blank(id) || !time.matches("[1-9][0-9]{0,9}")) {
                throw failed("GROUP_MEMBER_INVALID", false);
            }
            long joined = Long.parseLong(time);
            external.add(new Member(id, joined));
        }
        return List.copyOf(external);
    }

    /** Current customers visible to this app for the specified employee; failures must not clear a baseline. */
    public List<String> customers(String staffId) {
        if (blank(staffId)) throw failed("STAFF_ID_MISSING", false);
        String path = "externalcontact/list?userid=" + encode(staffId);
        JsonNode ids = authorized(path, null, false).path("external_userid");
        if (!ids.isArray()) throw failed("CUSTOMER_LIST_INVALID", false);
        List<String> result = new ArrayList<>();
        for (JsonNode id : ids) {
            if (!id.isTextual() || blank(id.textValue())) throw failed("CUSTOMER_LIST_INVALID", false);
            result.add(id.textValue());
        }
        return List.copyOf(result);
    }

    String customerName(String externalId) {
        if (blank(externalId) || externalId.length() > 256) throw failed("CUSTOMER_ID_INVALID", false);
        String path = "externalcontact/get?external_userid=" + encode(externalId);
        JsonNode customer = authorized(path, null, false, Duration.ofSeconds(2)).path("external_contact");
        String name = customer.path("name").textValue();
        if (!externalId.equals(customer.path("external_userid").textValue()) || blank(name)) {
            throw failed("CUSTOMER_PROFILE_INVALID", false);
        }
        name = name.strip();
        if (name.codePointCount(0, name.length()) > 128 || name.codePoints().anyMatch(Character::isISOControl)
                || name.contains(externalId)) throw failed("CUSTOMER_PROFILE_INVALID", false);
        return name;
    }

    private JsonNode authorized(String path, ObjectNode body, boolean sending) {
        return authorized(path, body, sending, CALL_BUDGET);
    }

    private JsonNode authorized(String path, ObjectNode body, boolean sending, Duration budget) {
        String tokenPrefix = path + (path.contains("?") ? "&" : "?") + "access_token=";
        long deadline = System.nanoTime() + budget.toNanos();
        String usedToken;
        try {
            usedToken = accessToken(deadline);
        } catch (ApiFailure failure) {
            // A transient token read failure occurs before any welcome message is submitted.
            // Use the remainder of the existing budget; never replay an uncertain send.
            if (!sending || !"WECOM_RESPONSE_UNAVAILABLE".equals(failure.getMessage())) throw failure;
            usedToken = accessToken(deadline);
        }
        try {
            return call(tokenPrefix + encode(usedToken), body, sending, deadline);
        } catch (ApiFailure failure) {
            Integer code = failure.errorCode();
            if (code == null || (code != 40014 && code != 42001)) throw failure;
            invalidate(usedToken);
        }
        // The platform explicitly rejected the first attempt before acting on it.
        return call(tokenPrefix + encode(accessToken(deadline)), body, sending, deadline);
    }

    private synchronized String accessToken(long deadline) {
        if (!token.isEmpty() && System.nanoTime() < validUntilNanos) return token;
        String corpId = env.getProperty("WECOM_CORP_ID");
        String secret = env.getProperty("WECOM_APP_SECRET");
        if (blank(secret)) secret = env.getProperty("WECOM_SECRET");
        if (blank(corpId) || blank(secret)) throw failed("WECOM_CREDENTIALS_MISSING", false);
        JsonNode data = call("gettoken?corpid=" + encode(corpId) + "&corpsecret=" + encode(secret),
                null, false, deadline);
        String fresh = data.path("access_token").asText("");
        long lifetime = data.path("expires_in").asLong(0);
        if (blank(fresh) || lifetime <= 0) throw failed("TOKEN_RESPONSE_INVALID", false);
        long cacheSeconds = Math.min(7200, lifetime) - Math.min(60, Math.max(1, lifetime / 10));
        token = fresh;
        validUntilNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(cacheSeconds);
        return token;
    }

    private synchronized void invalidate(String usedToken) {
        if (token.equals(usedToken)) {
            token = "";
            validUntilNanos = 0;
        }
    }

    private JsonNode call(String relativeUrl, ObjectNode body, boolean sending, long deadline) {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw failed("WECOM_BUDGET_EXHAUSTED", false);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(BASE + relativeUrl))
                .timeout(Duration.ofNanos(remaining))
                .header("Accept", "application/json");
        if (body == null) {
            request.GET();
        } else {
            request.header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        }
        CompletableFuture<HttpResponse<byte[]>> future = http.send(request.build(), info -> new LimitedBody());
        try {
            HttpResponse<byte[]> response = future.get(remaining, TimeUnit.NANOSECONDS);
            if (response.statusCode() != 200) throw failed("WECOM_HTTP_" + response.statusCode(), sending);
            JsonNode data = json.readTree(response.body());
            if (data == null || !data.path("errcode").isIntegralNumber() || !data.path("errcode").canConvertToInt()) {
                throw failed("WECOM_RESPONSE_INVALID", sending);
            }
            int code = data.get("errcode").intValue();
            if (code != 0) throw new ApiFailure("WECOM_API_" + code, code, false);
            return data;
        } catch (TimeoutException e) {
            future.cancel(true);
            throw failed("WECOM_TIMEOUT", sending);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw failed("WECOM_INTERRUPTED", sending);
        } catch (ExecutionException | java.io.IOException e) {
            throw failed("WECOM_RESPONSE_UNAVAILABLE", sending);
        }
    }

    private static String imageUrl(String value) {
        if (value.length() > 4096) throw failed("WELCOME_IMAGE_URL_INVALID", false);
        URI url;
        try {
            url = URI.create(value);
        } catch (IllegalArgumentException ignored) {
            throw failed("WELCOME_IMAGE_URL_INVALID", false);
        }
        String host = url.getHost() == null ? "" : url.getHost().toLowerCase(Locale.ROOT);
        boolean officialHost = host.endsWith(".qpic.cn") || host.equals("wwcdn.weixin.qq.com");
        boolean web = "https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme());
        if (!web || !officialHost || url.getPort() != -1 || url.getUserInfo() != null ||
                url.getFragment() != null || url.getPath().isBlank()) {
            throw failed("WELCOME_IMAGE_URL_INVALID", false);
        }
        return "https" + value.substring(value.indexOf(':'));
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static ApiFailure failed(String reason, boolean uncertain) { return new ApiFailure(reason, null, uncertain); }

    /** Bound streaming bodies including chunked responses before accumulating bytes. */
    static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private Flow.Subscription subscription;
        private int received;
        private boolean stopped;

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            delegate.onSubscribe(subscription);
        }
        @Override public void onNext(List<ByteBuffer> buffers) {
            if (stopped) return;
            for (ByteBuffer buffer : buffers) {
                if (buffer.remaining() > MAX_RESPONSE_BYTES - received) {
                    stopped = true;
                    subscription.cancel();
                    delegate.onError(new java.io.IOException("response length exceeded"));
                    return;
                }
                received += buffer.remaining();
            }
            delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error) { if (!stopped) delegate.onError(error); }
        @Override public void onComplete() { if (!stopped) delegate.onComplete(); }
    }
}
