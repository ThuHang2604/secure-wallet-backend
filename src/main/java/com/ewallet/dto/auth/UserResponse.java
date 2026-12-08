package com.ewallet.dto.auth;

import com.ewallet.entity.Role;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
@Schema(requiredProperties = { "id", "username", "email", "role" })
public class UserResponse {

    private Long id;
    private String username;
    private String email;
    private Role role;
}