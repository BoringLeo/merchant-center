package cn.merchant.promoter;

import cn.merchant.common.Telemetry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
class PortalController {
    private final PortalStore store;
    private final WechatGateway wx;
    private final Telemetry telemetry;
    private final JdbcTemplate db;
    private volatile boolean loginColumnAvailable;
    PortalController(PortalStore store, WechatGateway wx, Telemetry telemetry, JdbcTemplate db) {
        this.store=store; this.wx=wx; this.telemetry=telemetry; this.db=db;
    }
    record Profile(String id, String displayName, String avatarUrl) {}
    record ClaimInput(String industryCode,String requestKey,Integer version) {}
    private String sessionPerson(HttpServletRequest req) {
        var session=req.getSession(false);
        return session==null?null:(String)session.getAttribute("promoter");
    }
    private PortalStore.Person me(HttpServletRequest req) { return store.active(sessionPerson(req)); }
    private void signIn(HttpServletRequest req, PortalStore.Person person, String avatarUrl) {
        if (!loginColumnAvailable) loginColumnAvailable=db.queryForObject("""
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema=SCHEMA() AND LOWER(table_name)='mc_promoter'
                AND LOWER(column_name)='last_login_at'
                """,Integer.class)>0;
        if (loginColumnAvailable)
            db.update("UPDATE mc_promoter SET last_login_at=CURRENT_TIMESTAMP(3) WHERE id=? AND enabled=1",person.id());
        var old=req.getSession(false);
        if (old!=null) old.invalidate();
        var session=req.getSession(true);
        session.setAttribute("promoter",person.id());
        if (avatarUrl != null) session.setAttribute("avatarUrl",avatarUrl);
        telemetry.log("login","INFO",person.id(),"mode=wechat");
    }
    @GetMapping("/api/config")
    Map<String,Object> config(HttpServletRequest req) {
        var session=req.getSession(false);
        String notice=session==null?null:(String)session.getAttribute("loginNotice");
        if (notice!=null) session.removeAttribute("loginNotice");
        return Map.of("demo",false,"loginUrl","/auth/wechat/start","loginNotice",notice==null?"":notice);
    }
    @PostMapping("/api/visit")
    Map<String,Boolean> visit(HttpServletRequest req) {
        telemetry.log("visit","INFO",sessionPerson(req),"surface=h5");
        return Map.of("ok",true);
    }
    @GetMapping("/api/me")
    Profile profile(HttpServletRequest req) {
        var person=me(req);
        return new Profile(person.id(),person.displayName(),(String)req.getSession(false).getAttribute("avatarUrl"));
    }
    @PostMapping("/api/logout")
    Map<String,Boolean> logout(HttpServletRequest req) {
        HttpSession session=req.getSession(false);
        if(session!=null) session.invalidate();
        return Map.of("ok",true);
    }
    @GetMapping("/auth/wechat/start")
    ResponseEntity<Void> auth(HttpServletRequest req) {
        telemetry.log("wechat.authorize", "INFO", null, "mode=oauth");
        String state=UUID.randomUUID().toString().replace("-","");
        String url=wx.authorizeUrl(state);
        var session=req.getSession(true);
        session.setAttribute("oauthState",state);
        session.setAttribute("oauthAt",Instant.now().getEpochSecond());
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(org.springframework.http.CacheControl.noStore()).location(URI.create(url)).build();
    }
    @GetMapping("/auth/wechat/callback")
    ResponseEntity<Void> callback(@RequestParam(defaultValue="") String code,@RequestParam(defaultValue="") String state,HttpServletRequest req) {
        var session=req.getSession(false);
        String expected=session==null?null:(String)session.getAttribute("oauthState");
        Long created=session==null?null:(Long)session.getAttribute("oauthAt");
        if (expected==null || created==null || Instant.now().getEpochSecond()-created>600 || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),state.getBytes(StandardCharsets.UTF_8))) {
            throw new Problem(403,"授权会话失效，请从首页重新登录。");
        }
        session.removeAttribute("oauthState"); session.removeAttribute("oauthAt");
        if(code.isBlank() || code.length()>256) throw new Problem(403,"未取得有效授权，请从首页重新登录。");
        var identity=wx.exchange(code);
        signIn(req,store.bind(identity),identity.avatarUrl());
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create("/")).build();
    }
    @GetMapping("/api/industries")
    List<PortalStore.Industry> industries(HttpServletRequest req){me(req);return store.industries();}
    @PostMapping({"/api/industries/{code}/select","/api/industries/{code}/copy"})
    Map<String,Boolean> action(@PathVariable String code,HttpServletRequest req){
        var user=me(req);var industry=store.industry(code);
        String event=req.getRequestURI().endsWith("/copy")?"pitch_copy":"industry_select";
        telemetry.log(event,"INFO",user.id(),"industry="+industry.code());
        return Map.of("ok",true);
    }
    @PostMapping("/api/claims")
    PortalStore.Claim claim(@RequestBody ClaimInput input,HttpServletRequest req){
        var person=me(req);var claim=store.claim(person.id(),input.industryCode(),input.requestKey(),input.version());
        telemetry.log("claim","INFO",claim.channelKey(),"promoter="+person.id()+",industry="+claim.industryCode());
        return claim;
    }
    @GetMapping("/api/me/performance")
    Map<String,Object> performance(@RequestParam(defaultValue="friend") String type,
                                   @RequestParam(defaultValue="total") String period,
                                   @RequestParam(defaultValue="") String startDate,
                                   @RequestParam(defaultValue="") String endDate,
                                   @RequestParam(defaultValue="") String keyword,
                                   @RequestParam(defaultValue="1") int page,
                                   @RequestParam(defaultValue="20") int pageSize,
                                   @RequestParam(defaultValue="") String cursor,
                                   HttpServletRequest req) {
        var person = me(req);
        return store.performance(person.id(), new PerformanceQuery(type,period,startDate,endDate,keyword,page,pageSize,cursor));
    }
}
