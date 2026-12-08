package com.ewallet.security;

import static org.springframework.http.HttpMethod.POST;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.ewallet.config.RateLimitSettings;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Counts requests before they reach a controller, invalid ones included. Runs after authentication,
 * which transfers need to know the user. The login limit per account needs the body, so
 * AuthController applies it.
 */
// Not a @Component: Spring Boot would then also run it outside the security chain
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final RateLimitSettings settings;
    private final SecurityExceptionHandler errors;

    private final RequestMatcher login = path("/api/auth/login");
    private final RequestMatcher register = path("/api/auth/register");
    private final RequestMatcher refresh = path("/api/auth/refresh");
    private final RequestMatcher transfer = path("/api/transfers");

    public RateLimitFilter(RateLimiter limiter, RateLimitSettings settings, SecurityExceptionHandler errors) {
        this.limiter = limiter;
        this.settings = settings;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        Optional<Duration> wait = check(request);
        if (wait.isPresent()) {
            errors.tooManyRequests(request, response, wait.get());
            return;
        }
        filterChain.doFilter(request, response);
    }

    private Optional<Duration> check(HttpServletRequest request) {
        if (login.matches(request)) {
            return limiter.tryAcquire("login " + RateLimiter.clientOf(request), settings.loginPerIp());
        }
        if (register.matches(request)) {
            return limiter.tryAcquire("register " + RateLimiter.clientOf(request), settings.registerPerIp());
        }
        if (refresh.matches(request)) {
            return limiter.tryAcquire("refresh " + RateLimiter.clientOf(request), settings.refreshPerIp());
        }
        if (transfer.matches(request)) {
            // Without a user the request is refused with 401 further on
            Authentication user = SecurityContextHolder.getContext().getAuthentication();
            if (user != null) {
                return limiter.tryAcquire("transfer " + user.getName(), settings.transferPerUser());
            }
        }
        return Optional.empty();
    }

    private static RequestMatcher path(String path) {
        return PathPatternRequestMatcher.withDefaults().matcher(POST, path);
    }
}
