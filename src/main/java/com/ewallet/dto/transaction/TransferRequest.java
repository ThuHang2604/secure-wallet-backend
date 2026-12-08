package com.ewallet.dto.transaction;

import com.ewallet.dto.Amounts;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TransferRequest(
        // A String, so that a bad id is a VALIDATION_ERROR like any other field
        @NotNull(message = "Source wallet is required")
        @Pattern(regexp = "^[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$",
                message = "Source wallet must be a wallet id")
        @Schema(format = "uuid", description = "One of the caller's wallets") String fromWalletId,

        // Control characters are refused: PostgreSQL cannot store NUL
        @NotBlank(message = "Recipient is required")
        @Size(max = 255, message = "Recipient username is too long")
        @Pattern(regexp = "^\\P{Cc}*$", message = "Recipient username contains invalid characters")
        @Schema(description = "The recipient's username, in any letter case", example = "alice") String toUsername,

        @NotNull(message = "Amount is required")
        @Pattern(regexp = Amounts.INPUT_PATTERN, message = Amounts.INPUT_MESSAGE)
        @Schema(description = "Whole number of dong. A JSON integer is accepted too", example = "150000")
        String amount,

        @Size(max = 200, message = "Note must be at most 200 characters")
        @Pattern(regexp = "^\\P{Cc}*$", message = "Note must be a single line of text")
        @Schema(description = "Optional message kept with the transfer", example = "Lunch") String note) {

    // Runs during deserialization, so validation sees the trimmed values
    public TransferRequest {
        toUsername = toUsername == null ? null : toUsername.strip();
        note = note == null || note.isBlank() ? null : note.strip();
    }
}
