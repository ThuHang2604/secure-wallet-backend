package com.ewallet.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.Claims;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private static final String SESSION_CLAIM = "sid";

    // HS256 needs a key at least as long as its 256-bit output
    private static final int MIN_SECRET_BYTES = 32;

    private final SecretKey signInKey;
    private final String issuer;
    private final String audience;
    private final Duration accessTokenTtl;

    // Checked here so a bad setting stops the application at startup, not at the first login
    public JwtService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.issuer}") String issuer,
            @Value("${jwt.audience}") String audience,
            @Value("${jwt.access-token-ttl}") Duration accessTokenTtl) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < MIN_SECRET_BYTES) {
            // Never include the secret in the message
            throw new IllegalStateException("JWT_SECRET must be at least " + MIN_SECRET_BYTES + " bytes");
        }
        if (issuer.isBlank() || audience.isBlank()) {
            throw new IllegalStateException("jwt.issuer and jwt.audience must not be blank");
        }
        if (!accessTokenTtl.isPositive()) {
            throw new IllegalStateException("jwt.access-token-ttl must be positive");
        }
        this.signInKey = Keys.hmacShaKeyFor(key);
        this.issuer = issuer;
        this.audience = audience;
        this.accessTokenTtl = accessTokenTtl;
    }

    public String generateToken(String email, UUID sessionId) {
        Instant now = Instant.now();
        return Jwts.builder()
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(email)
                .claim(SESSION_CLAIM, sessionId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(signInKey, Jwts.SIG.HS256)
                .compact();
    }

    private Claims extractAllClaims(String token) {
        // Only HS256: the other HMAC algorithms would also verify against the same secret
        Claims claims = Jwts.parser()
                .sig().remove(Jwts.SIG.HS384).remove(Jwts.SIG.HS512).and()
                .verifyWith(signInKey)
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        // The parser rejects an expired token but accepts one that never expires
        if (claims.getExpiration() == null) {
            throw new MalformedJwtException("Token has no expiry");
        }
        return claims;
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    /** The login the token came from; null for a token issued before sessions were named. */
    public UUID extractSessionId(String token) {
        String sessionId = extractAllClaims(token).get(SESSION_CLAIM, String.class);
        return sessionId == null ? null : UUID.fromString(sessionId);
    }

    public Date extractExpiration(String token) {
        return extractAllClaims(token).getExpiration();
    }

    public boolean isTokenExpired(String token) {
        return extractExpiration(token).before(new Date());
    }

    public boolean validateToken(String token, String email) {
        return extractUsername(token).equals(email)
                && !isTokenExpired(token);
    }
}
