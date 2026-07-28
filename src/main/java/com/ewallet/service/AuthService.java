package com.ewallet.service;

import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;

public interface AuthService {
    void register(RegisterRequest request);
    LoginResponse login(LoginRequest request);
}
