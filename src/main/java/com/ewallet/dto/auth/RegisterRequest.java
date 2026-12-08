package com.ewallet.dto.auth;

import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.annotation.JsonIgnore;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

@Data

public class RegisterRequest {
    @NotBlank(message = "Username is required")
    @Size(min = 3, max = 50, message = "Username must be between 3 and 50 characters")
    // * rather than +: an empty value is already reported by the two rules above
    @Pattern(regexp = "^[A-Za-z0-9._-]*$", // anchored: OpenAPI patterns match substrings otherwise
           
            message = "Username may only contain letters, digits, dots, underscores and hyphens")
    private String username;

    @NotBlank(message = "Email is required")
    @Email(message = "Invalid email format")
    @Size(max = 254, message = "Email must be at most 254 characters")
    private String email;

    @NotBlank(message = "Password is required")
    @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
    @ToString.Exclude
    @Schema(description = "Also limited to 72 bytes in UTF-8")
    private String password;

    // BCrypt accepts at most 72 bytes, and non-ASCII characters take more than one byte
    @JsonIgnore
    @AssertTrue(message = "Password is too long")
    public boolean isPasswordWithinByteLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    // The setters run during deserialization, so validation sees the normalized values
    public void setUsername(String username) {
        this.username = username == null ? null : username.strip();
    }

    public void setEmail(String email) {
        this.email = Emails.normalize(email);
    }
}
