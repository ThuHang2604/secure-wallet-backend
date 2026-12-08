package com.ewallet.controller;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.dto.auth.UserResponse;
import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Create an account")
    @SecurityRequirements // public
    @ApiResponse(responseCode = "200", description = "Account created",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string")))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.CONFLICT, ErrorCode.UNSUPPORTED_MEDIA_TYPE })
    public ResponseEntity<String> register(@Valid @RequestBody RegisterRequest request) {
        authService.register(request);
        return ResponseEntity.ok("User registered successfully");
    }

    @PostMapping("/login")
    @Operation(summary = "Get an access token")
    @SecurityRequirements // public
    @ApiResponse(responseCode = "200", description = "Logged in",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = LoginResponse.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.INVALID_CREDENTIALS,
            ErrorCode.UNAUTHENTICATED, ErrorCode.UNSUPPORTED_MEDIA_TYPE })
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    @Operation(summary = "The logged-in user")
    @ApiResponse(responseCode = "200", description = "Current user",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = UserResponse.class)))
    @ApiErrors(ErrorCode.UNAUTHENTICATED)
    public ResponseEntity<UserResponse> getCurrentUser(Authentication authentication) {

        String email = authentication.getName();

        UserResponse response = authService.getCurrentUser(email);

        return ResponseEntity.ok(response);
    }
}
