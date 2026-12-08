package com.ewallet.dto.transaction;

import com.ewallet.dto.Amounts;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record TopUpRequest(
        // A String field also receives JSON numbers, as written, so the pattern covers both
        @NotNull(message = "Amount is required")
        @Pattern(regexp = Amounts.INPUT_PATTERN, message = Amounts.INPUT_MESSAGE)
        @Schema(description = "Whole number of dong. A JSON integer is accepted too", example = "150000")
        String amount) {
}
