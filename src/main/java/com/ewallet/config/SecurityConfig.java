package com.ewallet.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.unit.DataSize;
import org.springframework.security.web.firewall.HttpStatusRequestRejectedHandler;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.CorsFilter;

import com.ewallet.security.ApiCors;
import com.ewallet.security.JwtAuthenticationFilter;
import com.ewallet.security.ProxySecretFilter;
import com.ewallet.security.RateLimitFilter;
import com.ewallet.security.RequestSizeFilter;
import com.ewallet.security.RateLimiter;
import com.ewallet.security.SecurityHeaders;
import com.ewallet.security.SecurityExceptionHandler;

import jakarta.servlet.DispatcherType;

@Configuration
public class SecurityConfig {
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final SecurityExceptionHandler securityExceptionHandler;
    private final List<String> corsAllowedOrigins;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter,
            SecurityExceptionHandler securityExceptionHandler,
            @Value("${app.cors.allowed-origins}") List<String> corsAllowedOrigins) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.securityExceptionHandler = securityExceptionHandler;
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityHeaders securityHeaders(Environment environment,
            @Value("${springdoc.swagger-ui.enabled}") boolean swaggerUi) {
        return new SecurityHeaders(environment.acceptsProfiles(Profiles.of("prod")), swaggerUi);
    }

    // The firewall refuses malformed URLs before the filter chain, so before its headers
    @Bean
    public RequestRejectedHandler requestRejectedHandler(SecurityHeaders securityHeaders) {
        RequestRejectedHandler refuse = new HttpStatusRequestRejectedHandler();
        return (request, response, rejected) -> {
            securityHeaders.writeHeaders(request, response);
            refuse.handle(request, response, rejected);
        };
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, RateLimiter rateLimiter,
            RateLimitSettings rateLimits, SecurityHeaders securityHeaders,
            @Value("${app.proxy-secret}") String proxySecret,
            @Value("${app.max-request-body}") DataSize maxRequestBody) throws Exception {

        http
                // SecurityHeaders lists every header, so that there is one place to look
                .headers(headers -> headers.defaultsDisabled().addHeaderWriter(securityHeaders))
                // No CSRF token: only refresh and logout act on a cookie. It is SameSite=Strict, and the
                // CORS filter below refuses browser requests from origins that are not allowed
                .csrf(csrf -> csrf.disable())
                // Every request carries its own token. Without this, each refused request would leave a
                // session in memory for 30 minutes, and anyone can send refused requests
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Lets errors keep their own status; a direct request to /error still needs a token
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs/**",
                                "/swagger-resources/**",
                                "/webjars/**",
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/refresh",
                                "/api/auth/logout",
                                "/actuator/health")
                        .permitAll()
                        .requestMatchers("/api/admin/**").hasAuthority("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(securityExceptionHandler)
                        .accessDeniedHandler(securityExceptionHandler))
                // First, so that nothing else runs for a request that went around the proxy
                .addFilterBefore(new ProxySecretFilter(proxySecret, securityExceptionHandler), CorsFilter.class)
                // Ahead of authentication: preflights carry no token, and errors need CORS headers too
                .addFilterAt(ApiCors.filter(corsAllowedOrigins, securityExceptionHandler), CorsFilter.class)
                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class)
                // After CORS, so a browser can read the 429, and after authentication, to know the user
                .addFilterAfter(
                        new RateLimitFilter(rateLimiter, rateLimits, securityExceptionHandler),
                        JwtAuthenticationFilter.class)
                // After the rate limits, so that oversized requests are counted too
                .addFilterAfter(
                        new RequestSizeFilter((int) maxRequestBody.toBytes(), securityExceptionHandler),
                        RateLimitFilter.class);

        return http.build();
    }
}