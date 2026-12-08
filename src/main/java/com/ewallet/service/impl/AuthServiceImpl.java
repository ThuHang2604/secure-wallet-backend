package com.ewallet.service.impl;

import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.service.AuthService;
import com.ewallet.service.JwtService;
import com.ewallet.exception.BadRequestException;
import com.ewallet.exception.ConflictException;
import com.ewallet.exception.InvalidCredentialsException;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.dto.auth.UserResponse;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final WalletRepository walletRepository;

    private final TransactionOperations transaction;

    @Override
    public void register(RegisterRequest request) {
        rejectDuplicates(request);

        User user = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .passwordHash(
                        passwordEncoder.encode(request.getPassword()))
                .build();

        // Not @Transactional: after a failed insert PostgreSQL rejects every query until the
        // rollback, so the duplicate check below has to run outside the transaction
        try {
            transaction.executeWithoutResult(status -> {
                userRepository.save(user);
                walletRepository.save(Wallet.openFor(user));
            });
        } catch (DataIntegrityViolationException e) {
            // A concurrent registration can pass the check above and then hit the unique constraint
            rejectDuplicates(request);
            throw e;
        }
    }

    private void rejectDuplicates(RegisterRequest request) {
        if (userRepository.existsByUsernameIgnoringCase(request.getUsername())) {
            throw new ConflictException("Username already exists");
        }

        if (userRepository.existsByEmail(request.getEmail())) {
            throw new ConflictException("Email already in use");
        }
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(InvalidCredentialsException::new);

        // Same message for both cases so the response does not reveal that an account is disabled
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())
                || !Boolean.TRUE.equals(user.getIsActive())) {
            throw new InvalidCredentialsException();
        }

        String token = jwtService.generateToken(user.getEmail());

        return new LoginResponse(token, user.getUsername(), user.getEmail());

    }

    @Override
    public UserResponse getCurrentUser(String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("User not found"));

        return new UserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getRole());
                
    }
}
