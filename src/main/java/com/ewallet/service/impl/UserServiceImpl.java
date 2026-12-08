package com.ewallet.service.impl;

import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.user.ChangePasswordRequest;
import com.ewallet.dto.user.ProfileResponse;
import com.ewallet.dto.user.UpdateProfileRequest;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.User;
import com.ewallet.exception.InvalidCredentialsException;
import com.ewallet.repository.UserRepository;
import com.ewallet.service.AuditLog;
import com.ewallet.service.RefreshTokens;
import com.ewallet.service.UserService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transaction;
    private final AuditLog auditLog;
    private final RefreshTokens refreshTokens;

    @Override
    public ProfileResponse getProfile(String email) {
        return ProfileResponse.from(users.findByEmail(email).orElseThrow());
    }

    @Override
    public ProfileResponse updateProfile(String email, UpdateProfileRequest request) {
        return transaction.execute(status -> {
            User user = users.findByEmail(email).orElseThrow();
            user.setDisplayName(request.getDisplayName());
            return ProfileResponse.from(user);
        });
    }

    @Override
    public void changePassword(String email, ChangePasswordRequest request, UUID currentSession) {
        auditLog.recordingFailure(AuditAction.PASSWORD_CHANGE, email, () -> {
            transaction.executeWithoutResult(status -> {
                // Locked before the check, so of two changes at once only one can succeed
                User user = users.lockById(users.findIdByEmail(email).orElseThrow()).orElseThrow();
                if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
                    throw new InvalidCredentialsException();
                }
                user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
                refreshTokens.revokeOthers(user.getId(), currentSession);
                auditLog.success(AuditAction.PASSWORD_CHANGE, user.getId());
            });
            return null;
        });
    }
}
