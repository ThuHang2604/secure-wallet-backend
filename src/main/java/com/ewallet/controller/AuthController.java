package com.ewallet.controller;

import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.service.AuthService;
import com.ewallet.service.JwtService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final JwtService jwtService;

    @PostMapping("/register")
    public ResponseEntity<String> register(@RequestBody RegisterRequest request) {
        authService.register(request);
        return ResponseEntity.ok("User registered successfully");
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        LoginResponse response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/test-token")
    public String testToken() {
        return jwtService.generateToken("tester@example.com");
    }
}
