package com.ewallet.dto.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AdminActionRequest(
        // Control characters are refused: PostgreSQL cannot store NUL, and one line keeps the log readable
        @NotBlank(message = "Reason is required")
        @Size(max = 200, message = "Reason must be at most 200 characters")
        @Pattern(regexp = "^\\P{Cc}*$", message = "Reason must be a single line of text")
        @Schema(description = "Why the admin is doing this. It is kept permanently in the audit log, so it must "
                + "not contain personal data or secrets", example = "Owner reported the device as stolen")
        String reason) {

    // Runs during deserialization, so validation sees the trimmed value
    public AdminActionRequest {
        reason = reason == null ? null : reason.strip();
    }
}
