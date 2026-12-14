package cn.merchant.promoter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
class WechatGateway {
    private final Environment env;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private String token;
    private Instant tokenRefresh = Instant.EPOCH;
    WechatGateway(Environment env, ObjectMapper json) { this.env = env; this.json = json; }
    static class SafeRetry extends Problem {
        SafeRetry(int status, String message) { super(status, message); }
    }
    record Identity(String openId, String unionId, String displayName, String avatarUrl) {
        Identity {
            if (unionId == null || unionId.isBlank()) {
                throw new Problem(403, "当前授权未返回 UnionID，请联系管理员核对开放平台绑定。");
            }
            if (openId == null || openId.isBlank() || openId.length() > 128 || unionId.length() > 128
                    || !openId.equals(openId.strip()) || !unionId.equals(unionId.strip())) {
                throw new Problem(502, "微信登录身份格式异常，请重新授权。");
            }
        }
        Identity(String openId, String unionId, String displayName) {
            this(openId, unionId, displayName, null);
        }
    }
    record Contact(String configId, String qrUrl) {}

    String property(String name) {
        String value = env.getProperty(name);
        if (value == null || value.isBlank()) throw new Problem(503, "微信接入参数尚未配置，请联系管理员。");
        return value;
    }
    private static String encoded(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    String authorizeUrl(String state) {
        property("WECHAT_APP_SECRET"); // A redirect cannot complete without a server credential.
        URI callback;
        try { callback = URI.create(property("WECHAT_OAUTH_CALLBACK_URL")); }
        catch (IllegalArgumentException ex) { throw new Problem(503, "微信授权回调地址配置无效。"); }
        if (!"https".equalsIgnoreCase(callback.getScheme()) || callback.getHost() == null) {
            throw new Problem(503, "微信授权回调地址必须是公网 HTTPS 地址。");
        }
        return "https://open.weixin.qq.com/connect/oauth2/authorize?appid=" + encoded(property("WECHAT_APP_ID"))
                + "&redirect_uri=" + encoded(callback.toString())
                + "&response_type=code&scope=snsapi_userinfo&state=" + encoded(state) + "#wechat_redirect";
    }
    Identity exchange(String code) {
        JsonNode grant = call("https://api.weixin.qq.com/sns/oauth2/access_token?appid="
                + encoded(property("WECHAT_APP_ID")) + "&secret=" + encoded(property("WECHAT_APP_SECRET"))
                + "&code=" + encoded(code) + "&grant_type=authorization_code", null);
        String openId = field(grant, "openid");
        JsonNode me = call("https://api.weixin.qq.com/sns/userinfo?access_token=" + encoded(field(grant, "access_token"))
                + "&openid=" + encoded(openId) + "&lang=zh_CN", null);
        return identityFrom(grant, me);
    }
    private static String unionId(JsonNode data) {
        JsonNode value = data.path("unionid");
        if (value.isMissingNode() || value.isNull()) return "";
        if (!value.isTextual()) throw new Problem(502, "微信登录身份格式异常，请重新授权。");
        return value.textValue();
    }
    Identity identityFrom(JsonNode grant, JsonNode me) {
        String openId = field(grant, "openid");
        String grantedUnion = unionId(grant);
        String profileUnion = unionId(me);
        if (!grant.path("openid").isTextual() || !me.path("openid").isTextual()
                || !openId.equals(field(me, "openid")) || (!grantedUnion.isBlank() && !profileUnion.isBlank()
                && !grantedUnion.equals(profileUnion))) {
            throw new Problem(502, "微信登录身份不一致，请重新授权。");
        }
        String union = profileUnion.isBlank() ? grantedUnion : profileUnion;
        String display = me.path("nickname").asText("地推员");
        return new Identity(openId, union, display.isBlank() ? "地推员" : display,
                avatarUrl(me.path("headimgurl").asText("")));
    }
    private static String avatarUrl(String raw) {
        try {
            URI uri=URI.create(raw);
            String host=uri.getHost();
            if (host==null || uri.getRawUserInfo()!=null || uri.getPort()!=-1) return null;
            String lower=host.toLowerCase(java.util.Locale.ROOT);
            if (!(lower.endsWith(".qlogo.cn") || lower.endsWith(".qpic.cn"))) return null;
            if ("https".equalsIgnoreCase(uri.getScheme())) return uri.toString();
            if ("http".equalsIgnoreCase(uri.getScheme())) return "https"+uri.toString().substring(4);
        } catch (IllegalArgumentException invalid) {
            // Profile photos are optional. A malformed provider URL should not block sign-in.
        }
        return null;
    }
    private synchronized String token() {
        if (token != null && Instant.now().isBefore(tokenRefresh)) return token;
        JsonNode result = call("https://qyapi.weixin.qq.com/cgi-bin/gettoken?corpid="
                + encoded(property("WECOM_CORP_ID")) + "&corpsecret=" + encoded(property("WECOM_APP_SECRET")), null);
        token = field(result, "access_token");
        tokenRefresh = Instant.now().plusSeconds(Math.max(1, result.path("expires_in").asInt(7200) - 180));
        return token;
    }
    static Map<String,Object> contactRequest(String state, String staff) {
        // A channel may rotate between staff, but one contact QR always points to a single employee.
        if (staff == null || staff.isBlank() || staff.contains(",") || staff.contains("，"))
            throw new Problem(409,"请为客服二维码指定一名有效成员。");
        return Map.of("type", 1, "scene", 2, "user", List.of(staff), "state", state, "is_temp", false);
    }
    Contact createContact(String state, String staff) {
        var args = contactRequest(state, staff);
        String token;
        try { token = token(); } catch (Problem failure) { throw new SafeRetry(failure.status, failure.getMessage()); }
        JsonNode result = call("https://qyapi.weixin.qq.com/cgi-bin/externalcontact/add_contact_way?access_token="
                + encoded(token), args);
        return createdContact(result);
    }
    static Contact createdContact(JsonNode result) {
        String configId = field(result, "config_id");
        if (configId.length()>128) throw new Problem(502,"渠道配置编号异常，请联系运营核对。");
        // A missing or unusable QR requires a read-only lookup. Let the caller pin the ID first.
        if (!result.path("qr_code").asText("").isBlank()) {
            try { return new Contact(configId,qrUrl(result)); }
            catch (Problem invalidQr) { /* Query the original configuration instead. */ }
        }
        return new Contact(configId,null);
    }
    Contact confirmedContact(String state, String staff, String configId) {
        JsonNode remote = call("https://qyapi.weixin.qq.com/cgi-bin/externalcontact/get_contact_way?access_token="
                + encoded(token()),Map.of("config_id",configId)).path("contact_way");
        return verifyContact(remote,state,staff,configId);
    }
    static Contact verifyContact(JsonNode remote, String state, String staff, String configId) {
        JsonNode staffList=remote.path("user");
        if (!configId.equals(remote.path("config_id").asText()) || !state.equals(remote.path("state").asText())
                || remote.path("type").asInt()!=1 || remote.path("scene").asInt()!=2
                || !staffList.isArray() || staffList.size()!=1 || !staff.equals(staffList.get(0).asText()))
            throw new Problem(409,"企微渠道与本地签发记录不一致，已保留原状态。");
        return new Contact(configId,qrUrl(remote));
    }
    private static String qrUrl(JsonNode data) {
        try {
            URI uri=URI.create(field(data,"qr_code"));
            String host=uri.getHost();
            if (host!=null && uri.getRawUserInfo()==null && (uri.getPort()==-1 || uri.getPort()==443)) {
                if ("https".equalsIgnoreCase(uri.getScheme())) return uri.toString();
                // Historical WeCom responses use HTTP on Tencent's QR CDN. Serve the same asset over HTTPS.
                String lower=host.toLowerCase(java.util.Locale.ROOT);
                if ("http".equalsIgnoreCase(uri.getScheme()) && (lower.endsWith(".qpic.cn") || lower.endsWith(".weixin.qq.com")))
                    return "https"+uri.toString().substring(uri.getScheme().length());
            }
        } catch(IllegalArgumentException invalid) { /* Only a usable, secure image can be handed to the H5. */ }
        throw new Problem(502,"渠道码地址异常，已留待核对。");
    }
    private static String field(JsonNode result, String name) {
        String value = result.path(name).asText("");
        if (value.isBlank()) throw new Problem(502, "微信返回数据不完整，请联系管理员。");
        return value;
    }
    private JsonNode call(String url, Object body) {
        try {
            var builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8));
            if (body == null) builder.GET();
            else builder.header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) throw new Problem(502, "微信服务暂时不可用。");
            JsonNode result = json.readTree(response.body());
            if (result == null) throw new Problem(502, "微信返回数据为空。");
            int err = result.path("errcode").asInt(0);
            if (err != 0) {
                if (err == 40014 || err == 42001 || err == 40001) {
                    synchronized (this) { tokenRefresh = Instant.EPOCH; }
                }
                throw new SafeRetry(502, "微信接口返回错误码 " + err + "，请联系管理员。");
            }
            return result;
        } catch (Problem p) { throw p; }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new Problem(503, "微信服务请求已中断。");
        } catch (Exception ex) { throw new Problem(502, "微信接口通信异常，请联系管理员核对结果。"); }
    }
}
