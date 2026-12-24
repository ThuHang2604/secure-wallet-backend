package com.ewallet.service.impl;

import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.LoginResponse;
import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.service.AuditLog;
import com.ewallet.service.AuthService;
import com.ewallet.service.JwtService;
import com.ewallet.service.RefreshTokens;
import com.ewallet.dto.ErrorCode;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.BadRequestException;
import com.ewallet.exception.ConflictException;
import com.ewallet.exception.InvalidCredentialsException;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.dto.auth.UserResponse;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;

@Service
public class AuthServiceImpl implements AuthService {
    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final WalletRepository walletRepository;

    private final TransactionOperations transaction;

    private final AuditLog auditLog;

    private final RefreshTokens refreshTokens;

    // Compared with the password when the email is unknown. Made by the encoder, so it always costs
    // as much to check as a real one
    private final String unknownUserHash;

    public AuthServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
            WalletRepository walletRepository, TransactionOperations transaction, AuditLog auditLog,
            RefreshTokens refreshTokens) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.walletRepository = walletRepository;
        this.transaction = transaction;
        this.auditLog = auditLog;
        this.refreshTokens = refreshTokens;
        this.unknownUserHash = passwordEncoder.encode("no account has this password");
    }

    @Override
    public void register(RegisterRequest request) {
        try {
            createAccount(request);
        } catch (RuntimeException e) {
            auditLog.failure(AuditAction.REGISTER, null);
            throw e;
        }
    }

    private void createAccount(RegisterRequest request) {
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
                auditLog.success(AuditAction.REGISTER, user.getId());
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
    public Session login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail()).orElse(null);
        if (user == null) {
            // Otherwise the quicker answer would tell which emails have an account
            passwordEncoder.matches(request.getPassword(), unknownUserHash);
            auditLog.failure(AuditAction.LOGIN, null);
            throw new InvalidCredentialsException();
        }

        // Same message for both cases so the response does not reveal that an account is disabled
        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())
                || !Boolean.TRUE.equals(user.getIsActive())) {
            auditLog.failure(AuditAction.LOGIN, user.getId());
            throw new InvalidCredentialsException();
        }

        RefreshTokens.Issued refreshToken = transaction.execute(status -> {
            // The password may have changed, or the account been locked, since the checks above.
            // Both revoke the sessions they find, so one started after them would survive
            User current = userRepository.lockById(user.getId()).orElseThrow();
            if (!current.getPasswordHash().equals(user.getPasswordHash())
                    || !Boolean.TRUE.equals(current.getIsActive())) {
                return null;
            }
            auditLog.success(AuditAction.LOGIN, user.getId());
            return refreshTokens.start(current);
        });
        if (refreshToken == null) {
            auditLog.failure(AuditAction.LOGIN, user.getId());
            throw new InvalidCredentialsException();
        }

        return session(user, refreshToken);
    }

    @Override
    public Session refresh(String refreshToken) {
        // The transaction commits before anything is thrown, so a revocation is never rolled back
        RefreshTokens.Rotation rotation = transaction.execute(status -> refreshTokens.rotate(refreshToken));
        if (rotation instanceof RefreshTokens.Rotated rotated) {
            return session(rotated.user(), rotated.issued());
        }
        if (rotation instanceof RefreshTokens.Reused reused) {
            auditLog.failure(AuditAction.REFRESH_REUSE, reused.userId());
        }
        throw new ApiException(ErrorCode.UNAUTHENTICATED, "The session has ended, log in again");
    }

    @Override
    public void logout(String refreshToken) {
        transaction.executeWithoutResult(status -> refreshTokens.revoke(refreshToken)
                .ifPresent(userId -> auditLog.success(AuditAction.LOGOUT, userId)));
    }

    private Session session(User user, RefreshTokens.Issued refreshToken) {
        String accessToken = jwtService.generateToken(user.getEmail(), refreshToken.sessionId());
        return new Session(new LoginResponse(accessToken, user.getUsername(), user.getEmail()), refreshToken);
    }

    @Override
    public UserResponse getCurrentUser(String email) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new BadRequestException("User not found"));

        return new UserResponse(
                user.getUsername(),
                user.getEmail(),
                user.getRole());
                
    }
}
