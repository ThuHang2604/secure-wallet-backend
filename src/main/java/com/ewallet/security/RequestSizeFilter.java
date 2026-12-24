package com.ewallet.security;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refuses bodies larger than any real request needs. Tomcat limits only form posts, so without this a
 * JSON body of any size would be read into memory.
 */
// Not a @Component: Spring Boot would then also run it outside the security chain
public class RequestSizeFilter extends OncePerRequestFilter {

    private final int maxBytes;
    private final SecurityExceptionHandler errors;

    public RequestSizeFilter(int maxBytes, SecurityExceptionHandler errors) {
        this.maxBytes = maxBytes;
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        long declared = request.getContentLengthLong();
        if (declared > maxBytes) {
            errors.payloadTooLarge(request, response);
            return;
        }
        if (declared >= 0) {
            filterChain.doFilter(request, response); // Tomcat reads no further than the declared length
            return;
        }
        // No length: a chunked body, or none at all. Only reading it tells how long it is
        byte[] body = request.getInputStream().readNBytes(maxBytes + 1);
        if (body.length > maxBytes) {
            errors.payloadTooLarge(request, response);
            return;
        }
        filterChain.doFilter(new BufferedBodyRequest(request, body), response);
    }

    /** The same request, with the body that was already read. */
    private static final class BufferedBodyRequest extends HttpServletRequestWrapper {

        private final ServletInputStream body;

        private BufferedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = new BufferedBody(body);
        }

        @Override
        public ServletInputStream getInputStream() {
            return body;
        }
    }

    private static final class BufferedBody extends ServletInputStream {

        private final ByteArrayInputStream bytes;

        private BufferedBody(byte[] bytes) {
            this.bytes = new ByteArrayInputStream(bytes);
        }

        @Override
        public int read() {
            return bytes.read();
        }

        @Override
        public int read(byte[] target, int offset, int length) {
            return bytes.read(target, offset, length);
        }

        @Override
        public boolean isFinished() {
            return bytes.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new UnsupportedOperationException("Asynchronous reading is not used");
        }
    }
}
