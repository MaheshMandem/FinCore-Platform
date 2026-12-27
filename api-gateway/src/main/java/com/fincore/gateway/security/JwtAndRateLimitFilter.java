package com.fincore.gateway.security;

import com.fincore.gateway.ratelimit.RateLimiter;
import com.fincore.gateway.ratelimit.RateLimiter.RateLimitResult;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Component
public class JwtAndRateLimitFilter extends OncePerRequestFilter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String ATTR_USER_ID = "FINCORE_USER_ID";
    public static final String ATTR_USER_ROLE = "FINCORE_USER_ROLE";
    public static final String ATTR_TRACE_ID = "FINCORE_TRACE_ID";

    private final JwtService jwtService;
    private final RateLimiter rateLimiter;
    private final int maxRequestsPerMinute;

    public JwtAndRateLimitFilter(JwtService jwtService,
                                 RateLimiter rateLimiter,
                                 @Value("${fincore.rate-limit.requests-per-minute:60}") int maxRequestsPerMinute) {
        this.jwtService = jwtService;
        this.rateLimiter = rateLimiter;
        this.maxRequestsPerMinute = maxRequestsPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String traceId = request.getHeader(TRACE_ID_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString();
        }
        request.setAttribute(ATTR_TRACE_ID, traceId);
        response.setHeader(TRACE_ID_HEADER, traceId);

        String path = request.getRequestURI();
        if (path.equals("/") || path.equals("/index.html") || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs")) {
            chain.doFilter(request, response);
            return;
        }

        // 1. Validate JWT if Bearer token is present
        String clientRateKey = request.getRemoteAddr();
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            try {
                JwtService.TokenPayload payload = jwtService.verifyAndParse(token);
                var auth = new UsernamePasswordAuthenticationToken(
                        payload.subject(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + payload.role()))
                );
                SecurityContextHolder.getContext().setAuthentication(auth);
                request.setAttribute(ATTR_USER_ID, payload.subject());
                request.setAttribute(ATTR_USER_ROLE, payload.role());
                clientRateKey = payload.subject();
            } catch (Exception ex) {
                SecurityContextHolder.clearContext();
            }
        }

        // 2. Enforce Rate Limit (per user ID or IP)
        RateLimitResult rl = rateLimiter.tryConsume(clientRateKey, maxRequestsPerMinute);
        response.setHeader("X-RateLimit-Remaining", String.valueOf(rl.remaining()));
        if (!rl.allowed()) {
            response.setStatus(429);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.getWriter().write("{\"errorCode\":\"RATE_LIMIT_EXCEEDED\",\"message\":\"Too many requests\"}");
            return;
        }

        chain.doFilter(request, response);
    }
}
