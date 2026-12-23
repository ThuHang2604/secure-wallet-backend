package com.ewallet.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ewallet.config.RefreshTokenSettings;
import com.ewallet.entity.RefreshToken;
import com.ewallet.entity.RefreshTokenFamily;
import com.ewallet.entity.User;
import com.ewallet.repository.RefreshTokenFamilyRepository;
import com.ewallet.repository.RefreshTokenRepository;

import lombok.RequiredArgsConstructor;

/** Opaque, single-use tokens that keep a login alive. Every method needs the caller's transaction. */
@Component
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RefreshTokens {

    private static final SecureRandom RANDOM = new SecureRandom();

    // A reload can cancel a refresh after it was done here, so the browser never gets the new token
    // and sends the old one again. Kept short: a stolen token also works again in this time
    private static final Duration RETRY_GRACE = Duration.ofSeconds(10);

    private final RefreshTokenRepository tokens;
    private final RefreshTokenFamilyRepository families;
    private final RefreshTokenSettings settings;
    private final Clock clock;

    /** The only time the token itself exists on the server. */
    public record Issued(String token, Duration lifetime, UUID sessionId) {
        @Override
        public String toString() {
            return "Issued[lifetime=" + lifetime + "]";
        }
    }

    public sealed interface Rotation {
    }

    public record Rotated(User user, Issued issued) implements Rotation {
    }

    /** A used token came back, so someone has a copy: the whole family has been revoked. */
    public record Reused(Long userId) implements Rotation {
    }

    public record Refused() implements Rotation {
    }

    /** Starts a family for a new login. */
    public Issued start(User user) {
        Instant now = clock.instant();
        return issue(families.save(RefreshTokenFamily.of(user, now.plus(settings.maxSession()))), now);
    }

    /**
     * Trades a token for the next one, which is then the only unused token of its family. A token
     * used moments ago is taken for a retry and traded again. The token it was first traded for
     * then counts as used, so if someone else holds that one, their next refresh is seen as reuse.
     */
    public Rotation rotate(String presented) {
        RefreshTokenFamily family = lockFamily(presented).orElse(null);
        if (family == null || family.isRevoked()) {
            return new Refused();
        }
        Instant now = clock.instant();
        RefreshToken token = tokens.findByTokenHash(hash(presented)).orElseThrow();
        // Before the expiry check: an old copy is evidence of theft however old it is
        if (token.isUsed() && !now.isBefore(token.getUsedAt().plus(RETRY_GRACE))) {
            family.revoke(now);
            return new Reused(family.getUser().getId());
        }
        if (!now.isBefore(token.getExpiresAt()) || !Boolean.TRUE.equals(family.getUser().getIsActive())) {
            return new Refused();
        }
        tokens.markUnusedAsUsed(family.getId(), now);
        return new Rotated(family.getUser(), issue(family, now));
    }

    /** Ends the session the token belongs to. Returns its user if it was still open. */
    public Optional<Long> revoke(String presented) {
        return lockFamily(presented)
                .filter(family -> !family.isRevoked())
                .map(family -> {
                    family.revoke(clock.instant());
                    return family.getUser().getId();
                });
    }

    /** Ends the user's other sessions. With no current session given, ends all of them. */
    public void revokeOthers(Long userId, UUID currentSession) {
        // No family has a random ID made here, so nothing is spared
        UUID keep = currentSession != null ? currentSession : UUID.randomUUID();
        families.revokeAllExcept(userId, keep, clock.instant());
    }

    /** Whether the session an access token names is still open and belongs to that user. */
    // Its own transaction: the authentication filter runs outside any
    @Transactional(readOnly = true)
    public boolean isOpen(UUID sessionId, String email) {
        return families.existsByPublicIdAndUserEmailAndRevokedAtIsNull(sessionId, email);
    }

    private Optional<RefreshTokenFamily> lockFamily(String presented) {
        if (presented == null) {
            return Optional.empty();
        }
        return tokens.findFamilyId(hash(presented)).flatMap(families::lockById);
    }

    private Issued issue(RefreshTokenFamily family, Instant now) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiresAt = now.plus(settings.ttl());
        if (expiresAt.isAfter(family.getExpiresAt())) {
            expiresAt = family.getExpiresAt();
        }
        tokens.save(RefreshToken.of(family, hash(token), expiresAt));
        return new Issued(token, Duration.between(now, expiresAt), family.getPublicId());
    }

    // A fast hash is enough: the input is 256 random bits, so there is nothing to guess
    private static String hash(String token) {
        return Idempotency.hash(token);
    }
}
