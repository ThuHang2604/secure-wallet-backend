package com.ewallet.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.user.ChangePasswordRequest;
import com.ewallet.dto.user.ProfileResponse;
import com.ewallet.dto.user.UpdateProfileRequest;
import com.ewallet.service.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The caller's own account. There is no user ID in any path, so there is no one else's to ask for. */
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    @Operation(summary = "The caller's profile")
    @ApiResponse(responseCode = "200", description = "Profile",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProfileResponse.class)))
    @ApiErrors(ErrorCode.UNAUTHENTICATED)
    public ProfileResponse profile(Authentication authentication) {
        return userService.getProfile(authentication.getName());
    }

    @PatchMapping
    @Operation(summary = "Change the display name", description = "Only displayName can be changed; "
            + "other fields in the body are ignored.")
    @ApiResponse(responseCode = "200", description = "The updated profile",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProfileResponse.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE })
    public ProfileResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request,
            Authentication authentication) {
        return userService.updateProfile(authentication.getName(), request);
    }

    @PatchMapping("/password")
    @Operation(summary = "Change the password", description = "This session stays; every other session can no "
            + "longer refresh, though access tokens it already has work until they expire. A wrong current "
            + "password is INVALID_CREDENTIALS, which does not mean this session has ended.")
    @ApiResponse(responseCode = "204", description = "Password changed")
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.INVALID_CREDENTIALS,
            ErrorCode.UNAUTHENTICATED, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.RATE_LIMITED })
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
            Authentication authentication) {
        // Set by JwtAuthenticationFilter from the access token
        UUID currentSession = authentication.getDetails() instanceof UUID id ? id : null;
        userService.changePassword(authentication.getName(), request, currentSession);
        return ResponseEntity.noContent().build();
    }
}
