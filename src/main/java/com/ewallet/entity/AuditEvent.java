package com.ewallet.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// Append-only, and the database enforces it
@Entity
@Immutable
@Table(name = "audit_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private Long actorUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private AuditAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private AuditOutcome outcome;

    @Column(nullable = false, updatable = false, length = 64)
    private String requestId;

    @Column(updatable = false, length = 32)
    private String transactionReference;

    // These two are set for admin actions only
    @Column(updatable = false)
    private Long targetUserId;

    @Column(updatable = false, length = 200)
    private String reason;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public static AuditEvent of(AuditAction action, AuditOutcome outcome, Long actorUserId, String requestId,
            String transactionReference) {
        AuditEvent event = new AuditEvent();
        event.action = action;
        event.outcome = outcome;
        event.actorUserId = actorUserId;
        event.requestId = requestId;
        event.transactionReference = transactionReference;
        return event;
    }

    public static AuditEvent ofAdmin(AuditAction action, AuditOutcome outcome, Long actorUserId, String requestId,
            Long targetUserId, String reason) {
        AuditEvent event = of(action, outcome, actorUserId, requestId, null);
        event.targetUserId = targetUserId;
        event.reason = reason;
        return event;
    }
}
