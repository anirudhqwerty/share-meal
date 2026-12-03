package com.sharemeal.security;

import com.sharemeal.common.exception.ApiException;
import com.sharemeal.common.validation.Values;
import com.sharemeal.integration.supabase.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

public class BearerFilter extends OncePerRequestFilter {
    private final SupabaseGateway db;
    private final ObjectMapper json;
    private static final Pattern BEARER = Pattern.compile("^Bearer\\s+(\\S+)$",Pattern.CASE_INSENSITIVE);
    public BearerFilter(SupabaseGateway db, ObjectMapper json) { this.db=db; this.json=json; }
    @Override protected boolean shouldNotFilter(HttpServletRequest req) {
        String path=req.getRequestURI().substring(req.getContextPath().length());
        return "OPTIONS".equals(req.getMethod()) || !(List.of("/api/donations","/api/requests","/api/pickups","/api/notifications").stream().anyMatch(base->path.equals(base)||path.startsWith(base+"/"))
            || Set.of("/api/auth/register","/api/auth/me","/api/auth/preferences","/api/auth/push-token").contains(path));
    }
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        try {
            var match = BEARER.matcher(Optional.ofNullable(req.getHeader("Authorization")).orElse(""));
            if (!match.matches()) throw new ApiException(401,"Access token required");
            tools.jackson.databind.JsonNode user;
            try { user=db.verify(match.group(1)); }
            catch (SupabaseException e) {
                if (e.httpStatus() >= 400 && e.httpStatus() < 500) throw new ApiException(401,"Invalid or expired token");
                throw new ApiException(503,"Account verification is unavailable. Please try again.");
            } catch (Exception e) { throw new ApiException(503,"Account verification is unavailable. Please try again."); }
            if (user == null || !Values.uuid(user.path("id").asString(""))) throw new ApiException(401,"Invalid or expired token");
            tools.jackson.databind.JsonNode profile;
            try { profile=db.single("app_users",Values.query("select","role","id","eq."+user.get("id").asString())); }
            catch (Exception e) { throw new ApiException(503,"Could not verify your account. Please try again."); }
            var actor = new Actor(user.get("id").asString(),Values.string(user.get("email")),profile==null?null:Values.string(profile.get("role")));
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(actor,null,List.of()));
        } catch (ApiException e) {
            res.setStatus(e.status()); res.setContentType("application/json"); json.writeValue(res.getOutputStream(),Map.of("error",e.getMessage())); return;
        }
        chain.doFilter(req,res);
    }
}
