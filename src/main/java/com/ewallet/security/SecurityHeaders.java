package com.ewallet.security;

import static org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER;
import static org.springframework.security.web.header.writers.frameoptions.XFrameOptionsHeaderWriter.XFrameOptionsMode.DENY;

import java.util.ArrayList;
import java.util.List;

import org.springframework.security.web.header.HeaderWriter;
import org.springframework.security.web.header.writers.CacheControlHeadersWriter;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.HstsHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.XContentTypeOptionsHeaderWriter;
import org.springframework.security.web.header.writers.XXssProtectionHeaderWriter;
import org.springframework.security.web.header.writers.frameoptions.XFrameOptionsHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** The security headers every response carries. */
public class SecurityHeaders implements HeaderWriter {

    // The API returns data, so a browser that renders a response may load and run nothing
    static final String API_POLICY =
            "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";

    // Swagger UI is a page with its own scripts, styles and inline images
    static final String SWAGGER_UI_POLICY = "default-src 'self'; style-src 'self' 'unsafe-inline'; "
            + "img-src 'self' data:; frame-ancestors 'none'; base-uri 'none'; form-action 'self'";

    private final List<HeaderWriter> writers = new ArrayList<>();

    public SecurityHeaders(boolean hsts, boolean swaggerUi) {
        writers.add(new XContentTypeOptionsHeaderWriter());
        writers.add(new XFrameOptionsHeaderWriter(DENY));
        writers.add(new ReferrerPolicyHeaderWriter(NO_REFERRER));
        // The other two that Spring Security sends by default
        writers.add(new XXssProtectionHeaderWriter());
        writers.add(new CacheControlHeadersWriter());

        ContentSecurityPolicyHeaderWriter apiPolicy = new ContentSecurityPolicyHeaderWriter(API_POLICY);
        if (swaggerUi) {
            RequestMatcher page = new OrRequestMatcher(
                    PathPatternRequestMatcher.withDefaults().matcher("/swagger-ui.html"),
                    PathPatternRequestMatcher.withDefaults().matcher("/swagger-ui/**"));
            writers.add(new DelegatingRequestMatcherHeaderWriter(page,
                    new ContentSecurityPolicyHeaderWriter(SWAGGER_UI_POLICY)));
            writers.add(new DelegatingRequestMatcherHeaderWriter(new NegatedRequestMatcher(page), apiPolicy));
        } else {
            writers.add(apiPolicy);
        }

        if (hsts) {
            // On plain HTTP too: behind a proxy that ends TLS that is all the application sees, and
            // browsers ignore the header unless it reached them over HTTPS
            HstsHeaderWriter strictTransport = new HstsHeaderWriter();
            strictTransport.setRequestMatcher(AnyRequestMatcher.INSTANCE);
            writers.add(strictTransport);
        }
    }

    @Override
    public void writeHeaders(HttpServletRequest request, HttpServletResponse response) {
        writers.forEach(writer -> writer.writeHeaders(request, response));
    }
}
