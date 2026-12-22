package com.ewallet.service;

import java.util.function.Supplier;

import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import com.ewallet.entity.AuditAction;
import com.ewallet.entity.AuditEvent;
import com.ewallet.entity.AuditOutcome;
import com.ewallet.entity.User;
import com.ewallet.repository.AuditEventRepository;
import com.ewallet.repository.UserRepository;
import com.ewallet.web.RequestIdFilter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class AuditLog {

    private final AuditEventRepository events;
    private final UserRepository users;

    /** Joins the caller's transaction, so the record and the change it describes commit together. */
    public void success(AuditAction action, Long actorUserId) {
        save(action, AuditOutcome.SUCCESS, actorUserId, null);
    }

    /** The same, for a success that created a transaction. */
    public void success(AuditAction action, Long actorUserId, String transactionReference) {
        save(action, AuditOutcome.SUCCESS, actorUserId, transactionReference);
    }

    /**
     * Call outside any transaction, or a rollback would take the record with it. Never throws: the
     * caller already has an error to report.
     */
    public void failure(AuditAction action, Long actorUserId) {
        neverThrowing(action, () -> save(action, AuditOutcome.FAILURE, actorUserId, null));
    }

    /** An admin's action on a user. Joins the caller's transaction, like {@link #success}. */
    public void adminSuccess(AuditAction action, Long actorUserId, Long targetUserId, String reason) {
        saveAdmin(action, AuditOutcome.SUCCESS, actorUserId, targetUserId, reason);
    }

    /** A refused admin action; the target is null if none was found. Same rules as {@link #failure}. */
    public void adminFailure(AuditAction action, Long actorUserId, Long targetUserId, String reason) {
        neverThrowing(action, () -> saveAdmin(action, AuditOutcome.FAILURE, actorUserId, targetUserId, reason));
    }

    /** Runs a transactional operation and records a failure once it has rolled back. */
    public <T> T recordingFailure(AuditAction action, String actorEmail, Supplier<T> operation) {
        try {
            return operation.get();
        } catch (RuntimeException e) {
            failure(action, users.findByEmail(actorEmail).map(User::getId).orElse(null));
            throw e;
        }
    }

    private void neverThrowing(AuditAction action, Runnable write) {
        try {
            write.run();
        } catch (RuntimeException e) {
            // The type only: database messages can quote data
            log.error("Could not record a failed {}: {}", action, e.getClass().getSimpleName());
        }
    }

    private void saveAdmin(AuditAction action, AuditOutcome outcome, Long actorUserId, Long targetUserId,
            String reason) {
        events.save(AuditEvent.ofAdmin(action, outcome, actorUserId, MDC.get(RequestIdFilter.ATTRIBUTE),
                targetUserId, reason));
    }

    private void save(AuditAction action, AuditOutcome outcome, Long actorUserId, String transactionReference) {
        events.save(AuditEvent.of(action, outcome, actorUserId, MDC.get(RequestIdFilter.ATTRIBUTE),
                transactionReference));
    }
}
