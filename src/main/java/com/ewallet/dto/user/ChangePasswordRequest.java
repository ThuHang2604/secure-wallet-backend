package com.ewallet.dto.user;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

@Data
public class ChangePasswordRequest {

    // Limited as at login
    @NotBlank(message = "Current password is required")
    @Size(max = 72, message = "Current password must be at most 72 characters")
    @ToString.Exclude
    private String currentPassword;

    // The same rules as at registration
    @NotBlank(message = "New password is required")
    @Size(min = 8, max = 72, message = "New password must be between 8 and 72 characters")
    @ToString.Exclude
    @Schema(description = "Also limited to 72 bytes in UTF-8, and must differ from the current password")
    private String newPassword;

    // BCrypt accepts at most 72 bytes, and non-ASCII characters take more than one byte
    @JsonIgnore
    @AssertTrue(message = "New password is too long")
    public boolean isNewPasswordWithinByteLimit() {
        return newPassword == null || newPassword.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @JsonIgnore
    @AssertTrue(message = "New password must differ from the current one")
    public boolean isNewPasswordDifferent() {
        return newPassword == null || !newPassword.equals(currentPassword);
    }
}
