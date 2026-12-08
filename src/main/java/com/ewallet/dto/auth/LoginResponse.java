package com.ewallet.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.ToString;

@Data
@AllArgsConstructor
public class LoginResponse {
    @ToString.Exclude
    private String token;
    private String username;
    private String email;
    
}
