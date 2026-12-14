package cn.merchant.callback.infrastructure.wecom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/** WeCom customer-group QR for one already selected chat. No contact attribution comes from this QR. */
public final class GroupJoinWay {
    private static final String GROUPS = "externalcontact/groupchat/";
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    private final Post post;

    /** Authenticated transport. Never retry an ambiguous write; do not include secrets in exceptions. */
    @FunctionalInterface
    public interface Post {
        JsonNode post(String path, ObjectNode body, boolean write);
    }

    public GroupJoinWay(Post post) {
        this.post = Objects.requireNonNull(post);
    }

    /** qrUrl is a source image. Welcome attachments require a separate uploadimg URL or image media_id. */
    public record Qr(String configId, String qrUrl) {
        @Override public String toString() { return "GroupJoinWay.Qr[redacted]"; }
    }

    public static final class Failure extends IllegalStateException {
        private final boolean uncertain;

        private Failure(String code, boolean uncertain) {
            super(code);
            this.uncertain = uncertain;
        }

        /** A write may have succeeded without returning a usable config_id. */
        public boolean uncertain() { return uncertain; }
    }

    /**
     * Issue only for a new, reserved configuration. Persist the returned ID before any lookup.
     * If the result is uncertain, keep the reservation for reconciliation, not a new add request.
     */
    public String create(String groupId, String state) {
        validateTarget(groupId, state);
        ObjectNode request = JsonNodeFactory.instance.objectNode()
                .put("scene", 2).put("auto_create_room", 0).put("state", state);
        request.putArray("chat_id_list").add(groupId);
        JsonNode response = checked(post.post(GROUPS + "add_join_way", request, true), true);
        String configId = response.path("config_id").textValue();
        if (!identifier(configId)) throw new Failure("GROUP_QR_CONFIG_UNCONFIRMED", true);
        return configId;
    }

    /** Read only. An invalid/missing QR must never result in a replacement group configuration. */
    public Qr get(String groupId, String state, String configId) {
        validateTarget(groupId, state);
        if (!identifier(configId)) throw new IllegalArgumentException("GROUP_QR_CONFIG_INVALID");
        ObjectNode request = JsonNodeFactory.instance.objectNode().put("config_id", configId);
        JsonNode way = checked(post.post(GROUPS + "get_join_way", request, false), false).path("join_way");
        JsonNode chats = way.path("chat_id_list");
        if (!configId.equals(way.path("config_id").textValue()) ||
                !state.equals(way.path("state").textValue()) ||
                !number(way.path("scene"), 2) || !number(way.path("auto_create_room"), 0) ||
                !chats.isArray() || chats.size() != 1 || !groupId.equals(chats.get(0).textValue())) {
            throw new Failure("GROUP_QR_TARGET_MISMATCH", false);
        }
        return new Qr(configId, imageUrl(way.path("qr_code").textValue()));
    }

    private static JsonNode checked(JsonNode response, boolean write) {
        JsonNode code = response == null ? null : response.path("errcode");
        if (code == null || !code.isIntegralNumber() || !code.canConvertToInt()) {
            throw new Failure("GROUP_QR_RESPONSE_INVALID", write);
        }
        if (code.intValue() != 0) throw new Failure("WECOM_API_" + code.intValue(), false);
        return response;
    }

    private static boolean number(JsonNode value, int expected) {
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() == expected;
    }

    private static boolean identifier(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static void validateTarget(String groupId, String state) {
        if (!identifier(groupId)) throw new IllegalArgumentException("GROUP_QR_CHAT_INVALID");
        if (state == null || state.isBlank() || state.getBytes(StandardCharsets.UTF_8).length > 30 ||
                state.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))) {
            throw new IllegalArgumentException("GROUP_QR_STATE_INVALID");
        }
    }

    private static String imageUrl(String value) {
        if (value != null && value.length() <= 4096) {
            try {
                URI uri = URI.create(value);
                String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
                boolean official = host.endsWith(".qpic.cn") || host.equals("wwcdn.weixin.qq.com");
                boolean web = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
                if (official && web && uri.getRawUserInfo() == null && uri.getPort() == -1 &&
                        uri.getRawFragment() == null && uri.getRawPath().length() > 1) {
                    // Historical get_join_way responses use http on the Tencent QR CDN.
                    return "https" + value.substring(value.indexOf(':'));
                }
            } catch (IllegalArgumentException ignored) {
                // Never expose the upstream URL in an error.
            }
        }
        throw new Failure("GROUP_QR_IMAGE_INVALID", false);
    }
}
