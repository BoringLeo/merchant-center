package cn.merchant.promoter.adapter.web;

import cn.merchant.common.Telemetry;
import cn.merchant.promoter.application.ClaimService;
import cn.merchant.promoter.application.IdentityService;
import cn.merchant.promoter.application.IndustryService;
import cn.merchant.promoter.application.PerformanceService;
import cn.merchant.promoter.domain.PerformanceQuery;
import cn.merchant.promoter.domain.Problem;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class PortalController {
    public record Profile(String id, String displayName, String avatarUrl) {}
    public record ClaimInput(String industryCode, String requestKey, Integer version) {}

    private final IdentityService identities;
    private final IndustryService catalog;
    private final ClaimService claims;
    private final PerformanceService reports;
    private final Telemetry telemetry;

    public PortalController(IdentityService identities, IndustryService catalog, ClaimService claims,
                            PerformanceService reports, Telemetry telemetry) {
        this.identities = identities;
        this.catalog = catalog;
        this.claims = claims;
        this.reports = reports;
        this.telemetry = telemetry;
    }

    private String sessionPerson(HttpServletRequest req) {
        var session = req.getSession(false);
        return session == null ? null : (String) session.getAttribute("promoter");
    }

    private IdentityService.Person me(HttpServletRequest req) {
        return identities.active(sessionPerson(req));
    }

    private void signIn(HttpServletRequest req, IdentityService.Login login) {
        var old = req.getSession(false);
        if (old != null) old.invalidate();
        var session = req.getSession(true);
        session.setAttribute("promoter", login.person().id());
        if (login.avatarUrl() != null) session.setAttribute("avatarUrl", login.avatarUrl());
        telemetry.log("login", "INFO", login.person().id(), "mode=wechat");
    }

    @GetMapping("/api/config")
    public Map<String, Object> config(HttpServletRequest req) {
        var session = req.getSession(false);
        String notice = session == null ? null : (String) session.getAttribute("loginNotice");
        if (notice != null) session.removeAttribute("loginNotice");
        return Map.of("demo", false, "loginUrl", "/auth/wechat/start", "loginNotice", notice == null ? "" : notice);
    }

    @PostMapping("/api/visit")
    public Map<String, Boolean> visit(HttpServletRequest req) {
        telemetry.log("visit", "INFO", sessionPerson(req), "surface=h5");
        return Map.of("ok", true);
    }

    @GetMapping("/api/me")
    public Profile profile(HttpServletRequest req) {
        var person = me(req);
        return new Profile(person.id(), person.displayName(), (String) req.getSession(false).getAttribute("avatarUrl"));
    }

    @PostMapping("/api/logout")
    public Map<String, Boolean> logout(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session != null) session.invalidate();
        return Map.of("ok", true);
    }

    @GetMapping("/auth/wechat/start")
    public ResponseEntity<Void> auth(HttpServletRequest req) {
        telemetry.log("wechat.authorize", "INFO", null, "mode=oauth");
        String state = UUID.randomUUID().toString().replace("-", "");
        String url = identities.authorizeUrl(state);
        var session = req.getSession(true);
        session.setAttribute("oauthState", state);
        session.setAttribute("oauthAt", Instant.now().getEpochSecond());
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(URI.create(url)).build();
    }

    @GetMapping("/auth/wechat/callback")
    public ResponseEntity<Void> callback(@RequestParam(defaultValue="") String code,
                                         @RequestParam(defaultValue="") String state, HttpServletRequest req) {
        var session = req.getSession(false);
        String expected = session == null ? null : (String) session.getAttribute("oauthState");
        Long created = session == null ? null : (Long) session.getAttribute("oauthAt");
        if (expected == null || created == null || Instant.now().getEpochSecond() - created > 600 || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
            throw new Problem(403, "授权会话失效，请从首页重新登录。");
        }
        session.removeAttribute("oauthState");
        session.removeAttribute("oauthAt");
        signIn(req, identities.login(code));
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create("/")).build();
    }

    @GetMapping("/api/industries")
    public List<IndustryService.Listing> industries(HttpServletRequest req) {
        me(req);
        return catalog.list();
    }

    @PostMapping({"/api/industries/{code}/select", "/api/industries/{code}/copy"})
    public Map<String, Boolean> action(@PathVariable String code, HttpServletRequest req) {
        var user = me(req);
        var industry = catalog.find(code);
        String event = req.getRequestURI().endsWith("/copy") ? "pitch_copy" : "industry_select";
        telemetry.log(event, "INFO", user.id(), "industry=" + industry.code());
        return Map.of("ok", true);
    }

    @PostMapping("/api/claims")
    public ClaimService.Claim claim(@RequestBody ClaimInput input, HttpServletRequest req) {
        var person = me(req);
        var claim = claims.claim(person.id(), input.industryCode(), input.requestKey(), input.version());
        telemetry.log("claim", "INFO", claim.channelKey(), "promoter=" + person.id() + ",industry=" + claim.industryCode());
        return claim;
    }

    @GetMapping("/api/me/performance")
    public Map<String, Object> performance(@RequestParam(defaultValue="friend") String type,
                                            @RequestParam(defaultValue="total") String period,
                                            @RequestParam(defaultValue="") String startDate,
                                            @RequestParam(defaultValue="") String endDate,
                                            @RequestParam(defaultValue="") String keyword,
                                            @RequestParam(defaultValue="1") int page,
                                            @RequestParam(defaultValue="20") int pageSize,
                                            @RequestParam(defaultValue="") String cursor,
                                            HttpServletRequest req) {
        var person = me(req);
        var query = new PerformanceQuery(type, period, startDate, endDate, keyword, page, pageSize, cursor);
        return reports.performance(person.id(), query);
    }
}
