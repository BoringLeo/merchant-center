package cn.merchant.admin.infrastructure.wecom;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import cn.merchant.admin.domain.gateway.StaffRoster;
import cn.merchant.common.domain.BusinessException;

@Component
public class WecomStaffRoster implements StaffRoster.Remote {
    private record Profile(String id, String name, boolean active, Instant expires) {}
    private static final String API = "https://qyapi.weixin.qq.com/cgi-bin/";
    private final Environment env;
    private final Clock clock;
    private final Function<String, JsonNode> get;
    private final Map<String,Profile> profiles = new HashMap<>();
    private String token;
    private Instant tokenExpiry = Instant.EPOCH;
    private Instant refreshAt = Instant.EPOCH;
    private List<Option> cached = List.of();

    @Autowired
    public WecomStaffRoster(Environment env, ObjectMapper mapper) {
        this(env, Clock.systemUTC(), transport(mapper));
    }

    public WecomStaffRoster(Environment env, Clock clock, Function<String, JsonNode> get) {
        this.env = env;
        this.clock = clock;
        this.get = get;
    }

    @Override
    public boolean configured() {
        return !env.getProperty("WECOM_CORP_ID", "").isBlank()
                && !env.getProperty("WECOM_APP_SECRET", "").isBlank();
    }

    @Override
    public synchronized List<Option> options() {
        if (clock.instant().isBefore(refreshAt)) return cached;
        Set<String> ids = members();
        profiles.keySet().retainAll(ids);
        if (!ids.isEmpty()) refreshNames(ids);
        List<Option> result = new ArrayList<>();
        for (String id : ids) {
            Profile profile = profiles.get(id);
            if (profile == null || profile.active())
                result.add(new Option(id, profile == null ? id : profile.name()));
        }
        cached = List.copyOf(result);
        refreshAt = clock.instant().plusSeconds(60);
        return cached;
    }

    private Set<String> members() {
        for (int attempt=0; attempt<2; attempt++) {
            if (!clock.instant().isBefore(tokenExpiry)) {
                String corp = env.getProperty("WECOM_CORP_ID", "");
                String secret = env.getProperty("WECOM_APP_SECRET", "");
                if (corp.isBlank() || secret.isBlank()) throw new BusinessException(503, "企微客户联系应用尚未配置，请联系管理员");
                JsonNode auth = get.apply("gettoken?corpid="+encode(corp)+"&corpsecret="+encode(secret));
                success(auth);
                token = auth.path("access_token").asText("");
                if (token.isBlank()) throw unavailable();
                tokenExpiry = clock.instant().plusSeconds(Math.max(0, auth.path("expires_in").asInt(0)-180));
            }
            JsonNode response = get.apply("externalcontact/get_follow_user_list?access_token="+encode(token));
            if (Set.of(40001, 40014, 42001).contains(response.path("errcode").asInt(-1))) {
                tokenExpiry = Instant.EPOCH;
                if (attempt == 0) continue;
            }
            success(response);
            JsonNode list = response.path("follow_user");
            if (!list.isArray()) throw unavailable();
            Set<String> ids = new LinkedHashSet<>();
            for (JsonNode item : list) {
                if (!item.isTextual() || !item.asText().matches("(?U)[^\\s,，]{1,64}")) throw unavailable();
                ids.add(item.asText());
            }
            return ids;
        }
        throw unavailable();
    }

    // Resolve a bounded batch per refresh. Never fetch the entire company address book.
    private void refreshNames(Set<String> ids) {
        Instant now = clock.instant();
        List<Callable<Profile>> lookups = ids.stream()
                .filter(id -> !profiles.containsKey(id) || !now.isBefore(profiles.get(id).expires()))
                .sorted(Comparator.comparing(id -> profiles.containsKey(id) ? profiles.get(id).expires() : Instant.EPOCH))
                .limit(24)
                .<Callable<Profile>>map(id -> {
                    Profile previous = profiles.get(id);
                    return () -> profile(id, previous, now);
                })
                .toList();
        if (lookups.isEmpty()) return;
        try (var workers = Executors.newFixedThreadPool(4, Thread.ofVirtual().factory())) {
            for (var task : workers.invokeAll(lookups, 2, TimeUnit.SECONDS)) {
                if (task.state() == Future.State.SUCCESS) {
                    Profile person = task.resultNow();
                    profiles.put(person.id(), person);
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    private Profile profile(String id, Profile previous, Instant now) {
        JsonNode user = get.apply("user/get?access_token="+encode(token)+"&userid="+encode(id));
        if (user.path("errcode").asInt(-1) != 0 || !id.equals(user.path("userid").asText())) {
            // Apps with customer-contact access may lack permission to read names.
            boolean active = user.path("errcode").asInt() != 60111 && (previous == null || previous.active());
            return new Profile(id, previous == null ? id : previous.name(), active, now.plusSeconds(300));
        }
        String name = user.path("name").asText("").strip();
        boolean active = !user.has("status") || user.path("status").asInt(0) == 1;
        return new Profile(id, name.isBlank() ? id : name, active, now.plusSeconds(300));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static void success(JsonNode json) {
        if (!json.path("errcode").isInt()) throw unavailable();
        int error = json.path("errcode").intValue();
        if (error != 0) throw new BusinessException(502, "企微客服名单读取失败（错误码 " + error + "），请核对客户联系权限及可信 IP");
    }

    private static BusinessException unavailable() {
        return new BusinessException(502, "暂时无法获取企微客服名单，请稍后重试");
    }

    private static Function<String, JsonNode> transport(ObjectMapper mapper) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        return path -> {
            try {
                var request = HttpRequest.newBuilder(URI.create(API+path)).timeout(Duration.ofSeconds(4)).GET().build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) throw unavailable();
                JsonNode body = mapper.readTree(response.body());
                if (body == null || !body.isObject()) throw unavailable();
                return body;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw unavailable();
            } catch (IOException | IllegalArgumentException ex) {
                // Exceptions from the HTTP client can carry the query string, including credentials.
                throw unavailable();
            }
        };
    }
}
