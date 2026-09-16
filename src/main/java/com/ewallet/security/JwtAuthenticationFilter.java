package com.ewallet.security;

import com.ewallet.service.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import io.jsonwebtoken.JwtException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

        private final JwtService jwtService;
        private final UserDetailsService userDetailsService;

        @Override
        protected void doFilterInternal(
                        HttpServletRequest request,
                        HttpServletResponse response,
                        FilterChain filterChain) throws ServletException, IOException {

                String authHeader = request.getHeader("Authorization");
                System.out.println("AUTH HEADER = " + authHeader);

                if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                        filterChain.doFilter(request, response);
                        return;
                }

                try {
                        String jwt = authHeader.substring(7);

                        String email = jwtService.extractUsername(jwt);

                        UserDetails userDetails = userDetailsService.loadUserByUsername(email);

                        System.out.println("EMAIL FROM TOKEN = " + email);
                        System.out.println("USER FOUND = " + userDetails.getUsername());

                        if (jwtService.validateToken(jwt, userDetails.getUsername())) {

                                UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                                                userDetails,
                                                null,
                                                userDetails.getAuthorities());

                                SecurityContextHolder.getContext()
                                                .setAuthentication(authentication);

                                System.out.println("AUTHENTICATED = "
                                                + SecurityContextHolder.getContext()
                                                                .getAuthentication()
                                                                .isAuthenticated());
                        }

                } catch (JwtException e) {

                        System.out.println("INVALID JWT = " + e.getMessage());

                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                        return;
                }

                filterChain.doFilter(request, response);
        }
}