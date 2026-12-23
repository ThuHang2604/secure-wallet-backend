package com.ewallet.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses requests that did not come through the frontend's proxy, which adds a secret header. Someone
 * who calls the backend directly can put any address in X-Forwarded-For and so get around every limit
 * counted per address; the proxy replaces that header with the visitor's real address.
 */
// Not a @Component: Spring Boot would then also run it outside the security chain
public class ProxySecretFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Proxy-Secret";

    // The host checks this directly. It tells nothing but UP or DOWN
    private static final RequestMatcher HEALTH = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.GET, "/actuator/health");

    private final byte[] secret;
    private final AccessDeniedHandler onRefused;

    /** A blank secret turns the check off, for development. ProductionChecks requires one in prod. */
    public ProxySecretFilter(String secret, AccessDeniedHandler onRefused) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.onRefused = onRefused;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return secret.length == 0 || HEALTH.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String sent = request.getHeader(HEADER);
        // isEqual takes the same time wherever the values differ, so the secret cannot be guessed by timing
        if (sent == null || !MessageDigest.isEqual(secret, sent.getBytes(StandardCharsets.UTF_8))) {
            onRefused.handle(request, response, new AccessDeniedException("Request did not come through the proxy"));
            return;
        }
        filterChain.doFilter(request, response);
    }
}
