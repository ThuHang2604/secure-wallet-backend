package com.ewallet.service;

import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.dto.auth.UserResponse;

public interface AuthService {
    void register(RegisterRequest request);
    Session login(LoginRequest request);
    Session refresh(String refreshToken);
    void logout(String refreshToken);
    UserResponse getCurrentUser(String email);

    /** The response body, and the refresh token that goes into the cookie. */
    record Session(LoginResponse response, RefreshTokens.Issued refreshToken) {
    }
}
