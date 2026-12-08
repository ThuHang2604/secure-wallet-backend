package com.ewallet.dto.auth;

import lombok.Data;
import lombok.ToString;

@Data

public class RegisterRequest {
    private String username;

    private String email;

    @ToString.Exclude
    private String password;
}
