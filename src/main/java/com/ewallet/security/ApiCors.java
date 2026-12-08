package com.ewallet.security;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.DefaultCorsProcessor;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import com.ewallet.service.Idempotency;
import com.ewallet.web.RequestIdFilter;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Which browser origins may call the API, and with what. */
public final class ApiCors {

    // scheme://host[:port] and nothing else, which also rules out "*", "null" and wildcard hosts
    private static final Pattern ORIGIN = Pattern.compile("https?://(\\[[0-9a-fA-F:]+]|[A-Za-z0-9.-]+)(:\\d{1,5})?/?");

    private ApiCors() {
    }

    public static CorsFilter filter(List<String> allowedOrigins, AccessDeniedHandler onRejected) {
        List<String> origins = allowedOrigins.stream().filter(origin -> !origin.isBlank()).toList();
        for (String origin : origins) {
            if (!ORIGIN.matcher(origin).matches()) {
                throw new IllegalStateException(
                        "CORS_ALLOWED_ORIGINS entries must look like https://host[:port], got: " + origin);
            }
        }

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        // Credentials (cookies) only where the refresh cookie is set or read; elsewhere the token
        // travels in the Authorization header. The first matching path wins
        CorsConfiguration withCookie = rules(origins);
        withCookie.setAllowCredentials(true);
        for (String path : List.of("/api/auth/login", "/api/auth/refresh", "/api/auth/logout")) {
            source.registerCorsConfiguration(path, withCookie);
        }
        source.registerCorsConfiguration("/**", rules(origins));
        CorsFilter filter = new CorsFilter(source);
        filter.setCorsProcessor(new ErrorFormatCorsProcessor(onRejected));
        return filter;
    }

    private static CorsConfiguration rules(List<String> origins) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins); // none listed means no cross-origin access
        cors.setAllowedMethods(List.of("GET", "POST", "PATCH"));
        cors.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, RequestIdFilter.HEADER,
                Idempotency.HEADER));
        cors.setExposedHeaders(List.of(RequestIdFilter.HEADER, HttpHeaders.RETRY_AFTER));
        cors.setMaxAge(Duration.ofHours(1));
        return cors;
    }

    /** Spring rejects with a plain-text body; this keeps the API's error format. */
    private static final class ErrorFormatCorsProcessor extends DefaultCorsProcessor {

        private final AccessDeniedHandler onRejected;

        private ErrorFormatCorsProcessor(AccessDeniedHandler onRejected) {
            this.onRejected = onRejected;
        }

        @Override
        public boolean processRequest(CorsConfiguration config, HttpServletRequest request,
                HttpServletResponse response) throws IOException {
            boolean accepted = super.processRequest(config, request, response);
            if (!accepted) {
                try {
                    onRejected.handle(request, response, new AccessDeniedException("CORS request rejected"));
                } catch (ServletException e) {
                    throw new IOException(e);
                }
            }
            return accepted;
        }

        @Override
        protected void rejectRequest(ServerHttpResponse response) {
            // Written by processRequest, which has the request needed for path and requestId
        }
    }
}
