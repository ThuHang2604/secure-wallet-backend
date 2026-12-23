package com.ewallet.controller;

import java.util.UUID;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.admin.AdminActionRequest;
import com.ewallet.dto.admin.AdminAuditPage;
import com.ewallet.dto.admin.AdminTransactionPage;
import com.ewallet.dto.admin.AdminUserPage;
import com.ewallet.entity.AuditAction;
import com.ewallet.service.AdminService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService adminService;

    @GetMapping("/dashboard")
    @Operation(summary = "Admin dashboard (ADMIN role only)")
    @ApiResponse(responseCode = "200", description = "Dashboard",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string")))
    @ApiErrors({ ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED })
    public String getAdminDashboard() {
        return "Admin Dashboard";
    }

    @GetMapping("/users")
    @Operation(summary = "List and search user accounts (ADMIN role only)",
            description = "Highest id first. Gives the user id and wallet id that the lock and unlock endpoints "
                    + "take. The list includes admin accounts, which cannot be locked.")
    @ApiResponse(responseCode = "200", description = "One page",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AdminUserPage.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.ACCESS_DENIED })
    public AdminUserPage listUsers(
            @Parameter(description = "Part of the username or email, ignoring case. Leading and trailing spaces "
                    + "are ignored; empty lists everyone", schema = @Schema(type = "string", maxLength = 254,
                    defaultValue = "")) @RequestParam(defaultValue = "") String query,
            @Parameter(description = "Starts at 0", schema = @Schema(type = "integer", minimum = "0",
                    defaultValue = "0")) @RequestParam(defaultValue = "0") int page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size) {
        return adminService.listUsers(query, page, size);
    }

    @GetMapping("/transactions")
    @Operation(summary = "Look up transactions by reference or by user (ADMIN role only)",
            description = "Newest first. Both filters must match; with neither, every transaction is listed. "
                    + "The note users attach to a transfer is not shown.")
    @ApiResponse(responseCode = "200", description = "One page",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AdminTransactionPage.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.ACCESS_DENIED })
    public AdminTransactionPage listTransactions(
            @Parameter(description = "The exact reference, ignoring case. Leading and trailing spaces are ignored; "
                    + "empty means no filter", schema = @Schema(type = "string", maxLength = 32,
                    example = "TX9F2C41D07A6B3E58")) @RequestParam(required = false) String reference,
            @Parameter(description = "A user id from the user list: transactions that user sent or received, "
                    + "top-ups included. An unknown id gives an empty page", schema = @Schema(type = "integer",
                    format = "int64")) @RequestParam(required = false) Long userId,
            @Parameter(description = "Starts at 0", schema = @Schema(type = "integer", minimum = "0",
                    defaultValue = "0")) @RequestParam(defaultValue = "0") int page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size) {
        return adminService.listTransactions(reference, userId, page, size);
    }

    @GetMapping("/audit-logs")
    @Operation(summary = "Read the audit log (ADMIN role only)",
            description = "Newest first. Both filters must match; with neither, every event is listed. Read only: "
                    + "the log cannot be changed, and reading it is not itself recorded.")
    @ApiResponse(responseCode = "200", description = "One page",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = AdminAuditPage.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.ACCESS_DENIED })
    public AdminAuditPage listAuditEvents(
            @Parameter(description = "A user id from the user list: events that user did or that were done to "
                    + "them. An unknown id gives an empty page", schema = @Schema(type = "integer",
                    format = "int64")) @RequestParam(required = false) Long userId,
            @Parameter(description = "Only this action") @RequestParam(required = false) AuditAction action,
            @Parameter(description = "Starts at 0", schema = @Schema(type = "integer", minimum = "0",
                    defaultValue = "0")) @RequestParam(defaultValue = "0") int page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size) {
        return adminService.listAuditEvents(userId, action, page, size);
    }

    @PostMapping("/users/{id}/lock")
    @Operation(summary = "Lock a user account (ADMIN role only)",
            description = "The user can no longer log in, and every session ends at once, access tokens included. "
                    + "Only accounts with role USER can be locked.")
    @ApiResponse(responseCode = "204", description = "Locked")
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.BAD_REQUEST,
            ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.NOT_FOUND,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.ADMIN_TARGET, ErrorCode.STATE_UNCHANGED })
    public ResponseEntity<Void> lockUser(@PathVariable Long id, @Valid @RequestBody AdminActionRequest request,
            Authentication authentication) {
        adminService.lockUser(authentication.getName(), id, request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/unlock")
    @Operation(summary = "Unlock a user account (ADMIN role only)",
            description = "The user can log in again. Sessions ended by the lock stay ended.")
    @ApiResponse(responseCode = "204", description = "Unlocked")
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.BAD_REQUEST,
            ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.NOT_FOUND,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.ADMIN_TARGET, ErrorCode.STATE_UNCHANGED })
    public ResponseEntity<Void> unlockUser(@PathVariable Long id, @Valid @RequestBody AdminActionRequest request,
            Authentication authentication) {
        adminService.unlockUser(authentication.getName(), id, request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/wallets/{walletId}/lock")
    @Operation(summary = "Lock a wallet (ADMIN role only)",
            description = "Money can no longer move in or out; the balance stays as it is. The owner can still log "
                    + "in and see the wallet. Only wallets of accounts with role USER can be locked.")
    @ApiResponse(responseCode = "204", description = "Locked")
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.BAD_REQUEST,
            ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.NOT_FOUND,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.ADMIN_TARGET, ErrorCode.STATE_UNCHANGED })
    public ResponseEntity<Void> lockWallet(@PathVariable UUID walletId,
            @Valid @RequestBody AdminActionRequest request, Authentication authentication) {
        adminService.lockWallet(authentication.getName(), walletId, request.reason());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/wallets/{walletId}/unlock")
    @Operation(summary = "Unlock a wallet (ADMIN role only)", description = "Money can move again.")
    @ApiResponse(responseCode = "204", description = "Unlocked")
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.BAD_REQUEST,
            ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.NOT_FOUND,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.ADMIN_TARGET, ErrorCode.STATE_UNCHANGED })
    public ResponseEntity<Void> unlockWallet(@PathVariable UUID walletId,
            @Valid @RequestBody AdminActionRequest request, Authentication authentication) {
        adminService.unlockWallet(authentication.getName(), walletId, request.reason());
        return ResponseEntity.noContent().build();
    }
}
