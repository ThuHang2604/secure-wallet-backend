package com.ewallet.web;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Gives every request an ID that appears in the response header, error bodies and log lines. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE) // before Spring Security, so 401 and 403 have an ID too
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = "requestId";

    // A client value goes into logs, so no spaces, line breaks or unbounded length
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader(HEADER);
        String requestId = header != null && SAFE_ID.matcher(header).matches()
                ? header
                : UUID.randomUUID().toString();

        request.setAttribute(ATTRIBUTE, requestId); // survives the /error dispatch, unlike the MDC
        response.setHeader(HEADER, requestId);
        MDC.put(ATTRIBUTE, requestId);
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            // Errors thrown outside Spring MVC; logged here while the ID is still in the MDC
            UnexpectedErrors.log(request, e);
            if (!response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } finally {
            MDC.remove(ATTRIBUTE);
        }
    }
}
