package com.ewallet.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TopUpRequest;
import com.ewallet.dto.transaction.TransactionResponse;
import com.ewallet.dto.wallet.WalletResponse;
import com.ewallet.entity.AuditAction;
import com.ewallet.service.AuditLog;
import com.ewallet.service.Idempotency;
import com.ewallet.service.TopUpService;
import com.ewallet.service.WalletService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/wallets")
@RequiredArgsConstructor
public class WalletController {
    private final WalletService walletService;
    private final TopUpService topUpService;
    private final AuditLog auditLog;

    @GetMapping
    @Operation(summary = "The logged-in user's wallets",
            description = "Each user has one VND wallet, created at registration.")
    @ApiResponse(responseCode = "200", description = "Wallets", content = @Content(mediaType = "application/json",
            array = @ArraySchema(schema = @Schema(implementation = WalletResponse.class))))
    @ApiErrors(ErrorCode.UNAUTHENTICATED)
    public List<WalletResponse> getWallets(Authentication authentication) {
        return walletService.getWallets(authentication.getName());
    }

    @GetMapping("/{publicId}")
    @Operation(summary = "One of the logged-in user's wallets",
            description = "Another user's wallet is reported as not found.")
    @ApiResponse(responseCode = "200", description = "Wallet",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = WalletResponse.class)))
    @ApiErrors({ ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED, ErrorCode.NOT_FOUND })
    public WalletResponse getWallet(@PathVariable UUID publicId, Authentication authentication) {
        return walletService.getWallet(publicId, authentication.getName());
    }

    @PostMapping("/{publicId}/top-ups")
    @Operation(summary = "Add simulated money to one of the logged-in user's wallets",
            description = "No real money is involved. Repeating a request with the same Idempotency-Key returns "
                    + "the first result without adding money again.")
    @ApiResponse(responseCode = "200", description = "Done, now or by an earlier request with this key",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransactionResponse.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.BAD_REQUEST,
            ErrorCode.UNAUTHENTICATED, ErrorCode.NOT_FOUND, ErrorCode.IDEMPOTENCY_CONFLICT,
            ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.WALLET_LOCKED, ErrorCode.LIMIT_EXCEEDED,
            ErrorCode.DAILY_LIMIT_EXCEEDED })
    public TransactionResponse topUp(@PathVariable UUID publicId,
            // Optional to Spring so that a missing header is reported like any other invalid field
            @Parameter(required = true, description = "New for each top-up, the same when retrying one. A UUID works")
            @RequestHeader(name = Idempotency.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TopUpRequest request, Authentication authentication) {
        return auditLog.recordingFailure(AuditAction.TOP_UP, authentication.getName(),
                () -> topUpService.topUp(publicId, authentication.getName(), idempotencyKey,
                        new BigDecimal(request.amount())));
    }
}
