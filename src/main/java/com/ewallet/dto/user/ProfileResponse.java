package com.ewallet.dto.user;

import com.ewallet.entity.Role;
import com.ewallet.entity.User;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(requiredProperties = { "username", "email", "role" })
public record ProfileResponse(
        String username,
        String email,
        Role role,
        @Schema(description = "null until the user chooses one", types = { "string", "null" },
                example = "Nguyễn Thị Minh Khai") String displayName) {

    public static ProfileResponse from(User user) {
        return new ProfileResponse(user.getUsername(), user.getEmail(), user.getRole(), user.getDisplayName());
    }
}
