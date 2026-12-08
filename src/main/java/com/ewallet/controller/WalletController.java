package com.ewallet.controller;

import java.util.List;
import java.util.UUID;

import com.ewallet.config.ApiErrors;
import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.wallet.WalletResponse;
import com.ewallet.service.WalletService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/wallets")
@RequiredArgsConstructor
public class WalletController {
    private final WalletService walletService;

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
}
