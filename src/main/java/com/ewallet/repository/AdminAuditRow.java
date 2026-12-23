package com.ewallet.repository;

import java.time.Instant;

import com.ewallet.entity.AuditAction;
import com.ewallet.entity.AuditOutcome;

/** One audit event with the usernames of the users it names. Either user can be missing. */
public record AdminAuditRow(Long eventId, AuditAction action, AuditOutcome outcome, Long actorId,
        String actorUsername, Long targetId, String targetUsername, String reason, String transactionReference,
        String requestId, Instant createdAt) {
}
