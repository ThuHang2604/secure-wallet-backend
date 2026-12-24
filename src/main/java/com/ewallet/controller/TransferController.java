package com.ewallet.controller;

import java.math.BigDecimal;
import java.util.UUID;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionResponse;
import com.ewallet.dto.transaction.TransferRequest;
import com.ewallet.entity.AuditAction;
import com.ewallet.service.AuditLog;
import com.ewallet.service.Idempotency;
import com.ewallet.service.TransferService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
@RequiredArgsConstructor
public class TransferController {
    private final TransferService transferService;
    private final AuditLog auditLog;

    @PostMapping
    @Operation(summary = "Send money to another user",
            description = "Repeating a request with the same Idempotency-Key returns the first result without "
                    + "sending money again. A refused transfer changes nothing and does not use up the key.")
    @ApiResponse(responseCode = "200", description = "Done, now or by an earlier request with this key",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransactionResponse.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.MALFORMED_REQUEST, ErrorCode.UNAUTHENTICATED,
            ErrorCode.NOT_FOUND, ErrorCode.IDEMPOTENCY_CONFLICT, ErrorCode.UNSUPPORTED_MEDIA_TYPE,
            ErrorCode.RECIPIENT_NOT_FOUND, ErrorCode.SAME_WALLET, ErrorCode.WALLET_LOCKED,
            ErrorCode.CURRENCY_MISMATCH, ErrorCode.LIMIT_EXCEEDED, ErrorCode.DAILY_LIMIT_EXCEEDED,
            ErrorCode.INSUFFICIENT_FUNDS, ErrorCode.RATE_LIMITED })
    public TransactionResponse transfer(
            // Optional to Spring so that a missing header is reported like any other invalid field
            @Parameter(required = true, description = "New for each transfer, the same when retrying one. A UUID works")
            @RequestHeader(name = Idempotency.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request, Authentication authentication) {
        return auditLog.recordingFailure(AuditAction.TRANSFER, authentication.getName(),
                () -> transferService.transfer(authentication.getName(), idempotencyKey,
                        UUID.fromString(request.fromWalletId()), request.toUsername(),
                        new BigDecimal(request.amount()), request.note()));
    }
}
