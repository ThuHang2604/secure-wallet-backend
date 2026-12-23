package com.ewallet.dto.admin;

import java.time.Instant;
import java.util.UUID;

import com.ewallet.entity.Role;
import com.ewallet.entity.WalletStatus;

import io.swagger.v3.oas.annotations.media.Schema;

/** A user account as an admin sees it. No password hash, no balance and no internal wallet id. */
@Schema(requiredProperties = { "id", "username", "email", "role", "active", "createdAt" })
public record AdminUserItem(
        @Schema(description = "The id the user lock and unlock endpoints take") long id,
        String username,
        String email,
        @Schema(description = "null until the user chooses one", types = { "string", "null" },
                example = "Nguyễn Thị Minh Khai") String displayName,
        @Schema(description = "Only accounts with role USER can be locked") Role role,
        @Schema(description = "false while the account is locked") boolean active,
        Instant createdAt,
        @Schema(description = "The id the wallet lock and unlock endpoints take; null if the account has no "
                + "wallet", types = { "string", "null" }, format = "uuid") UUID walletId,
        @Schema(description = "null if the account has no wallet", types = { "string", "null" })
        WalletStatus walletStatus) {
}
