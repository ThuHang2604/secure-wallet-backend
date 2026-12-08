package com.ewallet.security;

import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;

import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.ewallet.config.RateLimitSettings;
import com.ewallet.config.RateLimitSettings.Limit;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Counts requests before they reach a controller, invalid ones included. Runs after authentication,
 * which transfers and password changes need to know the user. The login limit per account needs the body, so
 * AuthController applies it.
 */
// Not a @Component: Spring Boot would then also run it outside the security chain
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter limiter;
    private final RateLimitSettings settings;
    private final SecurityExceptionHandler errors;

    private final RequestMatcher login = path(POST, "/api/auth/login");
    private final RequestMatcher register = path(POST, "/api/auth/register");
    private final RequestMatcher refresh = path(POST, "/api/auth/refresh");
    private final RequestMatcher transfer = path(POST, "/api/transfers");
    private final RequestMatcher passwordChange = path(PATCH, "/api/users/me/password");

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
            return perUser("transfer ", settings.transferPerUser());
        }
        if (passwordChange.matches(request)) {
            return perUser("password ", settings.passwordChangePerUser());
        }
        return Optional.empty();
    }

    // Without a user the request is refused with 401 further on
    private Optional<Duration> perUser(String bucket, Limit limit) {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        return user == null ? Optional.empty() : limiter.tryAcquire(bucket + user.getName(), limit);
    }

    private static RequestMatcher path(HttpMethod method, String path) {
        return PathPatternRequestMatcher.withDefaults().matcher(method, path);
    }
}
