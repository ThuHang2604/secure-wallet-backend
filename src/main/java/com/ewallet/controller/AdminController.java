package com.ewallet.controller;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.admin.AdminActionRequest;
import com.ewallet.service.AdminService;

import io.swagger.v3.oas.annotations.Operation;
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
}
