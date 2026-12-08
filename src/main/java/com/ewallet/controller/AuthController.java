package com.ewallet.controller;

import com.ewallet.config.ApiErrors;
import com.ewallet.config.RateLimitSettings;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.dto.auth.UserResponse;
import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.exception.RateLimitedException;
import com.ewallet.security.RateLimiter;
import com.ewallet.security.RefreshCookie;
import com.ewallet.service.AuthService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final RefreshCookie refreshCookie;
    private final RateLimiter rateLimiter;
    private final RateLimitSettings rateLimits;

    private static final String SETS_COOKIE =
            "The refresh token: HttpOnly, SameSite=Strict, Path=/api/auth, Secure unless configured off";

    @PostMapping("/register")
    @Operation(summary = "Create an account")
    @SecurityRequirements // public
    @ApiResponse(responseCode = "200", description = "Account created",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string")))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.CONFLICT, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.RATE_LIMITED })
    public ResponseEntity<String> register(@Valid @RequestBody RegisterRequest request) {
        authService.register(request);
        return ResponseEntity.ok("User registered successfully");
    }

    @PostMapping("/login")
    @Operation(summary = "Get an access token")
    @SecurityRequirements // public
    @ApiResponse(responseCode = "200", description = "Logged in",
            headers = @Header(name = HttpHeaders.SET_COOKIE, description = SETS_COOKIE,
                    schema = @Schema(type = "string")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = LoginResponse.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.INVALID_CREDENTIALS,
            ErrorCode.UNAUTHENTICATED, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.RATE_LIMITED })
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        // The email is already normalized, so another spelling of it is not another bucket
        rateLimiter.tryAcquire("login " + RateLimiter.clientOf(httpRequest) + " " + request.getEmail(),
                rateLimits.loginPerAccount())
                .ifPresent(wait -> {
                    throw new RateLimitedException(wait);
                });
        return withRefreshCookie(authService.login(request));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Get a new access token", description = "Takes the " + RefreshCookie.NAME
            + " cookie, no Authorization header. The cookie is replaced each time and each token works once: "
            + "sending an old one ends the session, so never run two refreshes at the same time.")
    @SecurityRequirements // the cookie is the credential
    @ApiResponse(responseCode = "200", description = "Refreshed",
            headers = @Header(name = HttpHeaders.SET_COOKIE, description = SETS_COOKIE,
                    schema = @Schema(type = "string")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = LoginResponse.class)))
    @ApiErrors({ ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.RATE_LIMITED })
    public ResponseEntity<LoginResponse> refresh(
            @Parameter(hidden = true) @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        return withRefreshCookie(authService.refresh(refreshToken));
    }

    @PostMapping("/logout")
    @Operation(summary = "End the session", description = "Takes the " + RefreshCookie.NAME + " cookie and clears "
            + "it. Succeeds even with no session. Access tokens already issued work until they expire.")
    @SecurityRequirements // the cookie is the credential
    @ApiResponse(responseCode = "204", description = "Logged out")
    @ApiErrors(ErrorCode.ACCESS_DENIED)
    public ResponseEntity<Void> logout(
            @Parameter(hidden = true) @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.cleared())
                .build();
    }

    private ResponseEntity<LoginResponse> withRefreshCookie(AuthService.Session session) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie.holding(
                        session.refreshToken().token(), session.refreshToken().lifetime()))
                .body(session.response());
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
