package com.ewallet.dto.admin;

import java.time.Instant;

import com.ewallet.entity.AuditAction;
import com.ewallet.entity.AuditOutcome;
import com.ewallet.repository.AdminAuditRow;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An audit event as an admin sees it. Users are named by id and username only: an email address is personal
 * data the admin does not need to follow what happened.
 */
@Schema(requiredProperties = { "id", "action", "outcome", "actorId", "actorUsername", "targetId",
        "targetUsername", "reason", "transactionReference", "requestId", "createdAt" })
public record AdminAuditItem(
        @Schema(description = "Higher ids are newer") long id,
        AuditAction action,
        AuditOutcome outcome,
        @Schema(description = "The user who acted, as in the user list; null when no account matched, as for a "
                + "login with an unknown email or a refused registration", types = { "integer", "null" },
                format = "int64") Long actorId,
        @Schema(description = "null when actorId is null", types = { "string", "null" }, example = "alice")
        String actorUsername,
        @Schema(description = "The user an admin acted on; null for events that are not admin actions, and for "
                + "a refused admin action whose target was not found", types = { "integer", "null" },
                format = "int64") Long targetId,
        @Schema(description = "null when targetId is null", types = { "string", "null" }, example = "bob")
        String targetUsername,
        @Schema(description = "The reason the admin gave; null for events that are not admin actions",
                types = { "string", "null" }, example = "Owner reported the phone stolen") String reason,
        @Schema(description = "Set for a successful top-up or transfer; null otherwise",
                types = { "string", "null" }, example = "TX9F2C41D07A6B3E58") String transactionReference,
        @Schema(description = "The X-Request-Id of the request, to find its log lines") String requestId,
        Instant createdAt) {

    public static AdminAuditItem from(AdminAuditRow row) {
        return new AdminAuditItem(row.eventId(), row.action(), row.outcome(), row.actorId(), row.actorUsername(),
                row.targetId(), row.targetUsername(), row.reason(), row.transactionReference(), row.requestId(),
                row.createdAt());
    }
}
