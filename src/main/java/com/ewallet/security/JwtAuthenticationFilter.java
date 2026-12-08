package com.ewallet.security;

import com.ewallet.service.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.io.IOException;
import io.jsonwebtoken.JwtException;

@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

        private final JwtService jwtService;
        private final UserDetailsService userDetailsService;
        private final SecurityExceptionHandler securityExceptionHandler;

        // These authenticate with the refresh cookie. A client whose access token has just expired may
        // still attach it, and that must not stop it refreshing or logging out
        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
                String path = request.getServletPath();
                return path.equals("/api/auth/refresh") || path.equals("/api/auth/logout");
        }

        @Override
        protected void doFilterInternal(
                        HttpServletRequest request,
                        HttpServletResponse response,
                        FilterChain filterChain) throws ServletException, IOException {

                String authHeader = request.getHeader("Authorization");

                if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                        filterChain.doFilter(request, response);
                        return;
                }

                try {
                        String jwt = authHeader.substring(7);

                        String email = jwtService.extractUsername(jwt);

                        UserDetails userDetails = userDetailsService.loadUserByUsername(email);

                        if (!userDetails.isEnabled()) {
                                securityExceptionHandler.commence(request, response, new DisabledException("User is disabled"));
                                return;
                        }

                        if (jwtService.validateToken(jwt, userDetails.getUsername())) {

                                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                                                userDetails,
                                                null,
                                                userDetails.getAuthorities());
                                // Which session this is, for a password change to spare
                                authentication.setDetails(jwtService.extractSessionId(jwt));

                                SecurityContextHolder.getContext()
                                                .setAuthentication(authentication);
                        }

                } catch (JwtException | UsernameNotFoundException e) {
                        // Log the exception type only, never the token or header
                        log.debug("Rejected JWT: {}", e.getClass().getSimpleName());
                        securityExceptionHandler.commence(request, response, new InsufficientAuthenticationException("Invalid JWT token", e));
                        return;
                }

                filterChain.doFilter(request, response);
        }
}