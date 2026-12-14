package cn.merchant.promoter.adapter.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class PortalOriginFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws ServletException,IOException {
        if (req.getRequestURI().startsWith("/api/") || req.getRequestURI().startsWith("/auth/"))
            res.setHeader("Cache-Control","no-store");
        if ("POST".equals(req.getMethod()) && ("cross-site".equalsIgnoreCase(req.getHeader("Sec-Fetch-Site")) || !originAllowed(req))) {
            res.setStatus(403);res.setContentType("application/json;charset=UTF-8");
            res.getWriter().write("{\"message\":\"请求来源不匹配。\"}");return;
        }
        chain.doFilter(req,res);
    }
    private boolean originAllowed(HttpServletRequest req) {
        String value=req.getHeader("Origin");
        if (value==null) return true;
        try {
            URI origin=URI.create(value);
            int port=origin.getPort()<0?("https".equalsIgnoreCase(origin.getScheme())?443:80):origin.getPort();
            return req.getScheme().equalsIgnoreCase(origin.getScheme()) && req.getServerName().equalsIgnoreCase(origin.getHost())
                    && req.getServerPort()==port;
        } catch(IllegalArgumentException e){return false;}
    }
}
