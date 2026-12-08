package com.ewallet.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.ToString;

@Data
@AllArgsConstructor
@Schema(requiredProperties = { "token", "username", "email" })
public class LoginResponse {
    @ToString.Exclude
    private String token;
    private String username;
    private String email;
    
}
