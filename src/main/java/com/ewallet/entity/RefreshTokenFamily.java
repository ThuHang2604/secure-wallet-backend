package com.ewallet.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Everything one login can be refreshed into. */
@Entity
@Table(name = "refresh_token_families")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RefreshTokenFamily {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Names the session in access tokens, as their sid claim
    @Column(nullable = false, unique = true, updatable = false)
    private UUID publicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    private Instant revokedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public static RefreshTokenFamily of(User user, Instant expiresAt) {
        RefreshTokenFamily family = new RefreshTokenFamily();
        family.publicId = UUID.randomUUID();
        family.user = user;
        family.expiresAt = expiresAt;
        return family;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public void revoke(Instant now) {
        revokedAt = now;
    }
}
