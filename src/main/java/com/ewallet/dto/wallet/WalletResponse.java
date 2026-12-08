package com.ewallet.dto.wallet;

import java.util.UUID;

import com.ewallet.dto.Amounts;
import com.ewallet.entity.CurrencyCode;
import com.ewallet.entity.Wallet;
import com.ewallet.entity.WalletStatus;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = { "id", "currency", "balance", "status" })
public record WalletResponse(
        @Schema(description = "Public identifier of the wallet") UUID id,
        CurrencyCode currency,
        @Schema(description = "Whole number of dong, as a string so that clients do not lose precision",
                pattern = "^[0-9]+$", example = "150000") String balance,
        WalletStatus status) {

    public static WalletResponse from(Wallet wallet) {
        return new WalletResponse(wallet.getPublicId(), wallet.getCurrency(),
                Amounts.format(wallet.getBalance()), wallet.getStatus());
    }
}
