package com.ewallet.controller;

import java.util.UUID;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.transaction.TransactionItem;
import com.ewallet.dto.transaction.TransactionPage;
import com.ewallet.entity.TransactionType;
import com.ewallet.service.TransactionHistoryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {
    private final TransactionHistoryService historyService;

    @GetMapping
    @Operation(summary = "The logged-in user's transactions",
            description = "Top-ups, money sent and money received, newest first.")
    @ApiResponse(responseCode = "200", description = "One page",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransactionPage.class)))
    @ApiErrors({ ErrorCode.VALIDATION_ERROR, ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED })
    public TransactionPage list(
            @Parameter(description = "Only this type") @RequestParam(required = false) TransactionType type,
            @Parameter(description = "Starts at 0", schema = @Schema(type = "integer", minimum = "0",
                    defaultValue = "0")) @RequestParam(defaultValue = "0") int page,
            @Parameter(schema = @Schema(type = "integer", minimum = "1", maximum = "50", defaultValue = "20"))
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        return historyService.list(authentication.getName(), type, page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One of the logged-in user's transactions",
            description = "A transaction the user is not part of is reported as not found.")
    @ApiResponse(responseCode = "200", description = "Transaction",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = TransactionItem.class)))
    @ApiErrors({ ErrorCode.BAD_REQUEST, ErrorCode.UNAUTHENTICATED, ErrorCode.NOT_FOUND })
    public TransactionItem get(@PathVariable UUID id, Authentication authentication) {
        return historyService.get(authentication.getName(), id);
    }
}
