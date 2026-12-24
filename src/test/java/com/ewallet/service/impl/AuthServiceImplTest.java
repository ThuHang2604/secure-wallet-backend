package com.ewallet.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.auth.LoginRequest;
import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.entity.User;
import com.ewallet.exception.ConflictException;
import com.ewallet.exception.InvalidCredentialsException;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.AuditLog;
import com.ewallet.service.JwtService;
import com.ewallet.service.RefreshTokens;

class AuthServiceImplTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final RefreshTokens refreshTokens = mock(RefreshTokens.class);
    private final AuthServiceImpl service = new AuthServiceImpl(users, passwordEncoder,
            mock(JwtService.class), mock(WalletRepository.class), TransactionOperations.withoutTransaction(),
            mock(AuditLog.class), refreshTokens);

    @Test
    void duplicateInsertedByAConcurrentRequestIsAConflict() {
        RegisterRequest request = new RegisterRequest();
        request.setUsername("erin");
        request.setEmail("erin@example.com");
        request.setPassword("integration-test-pw");
        // Not there at the first check, there once the insert has failed
        when(users.existsByEmail("erin@example.com")).thenReturn(false, true);
        when(users.save(any(User.class))).thenThrow(new DataIntegrityViolationException("unique"));

        assertThatThrownBy(() -> service.register(request)).isInstanceOf(ConflictException.class);
    }

    @Test
    void anUnknownEmailCostsAPasswordCheckToo() {
        PasswordEncoder bcrypt = spy(new BCryptPasswordEncoder());
        AuthServiceImpl login = new AuthServiceImpl(users, bcrypt, mock(JwtService.class),
                mock(WalletRepository.class), TransactionOperations.withoutTransaction(), mock(AuditLog.class),
                refreshTokens);
        LoginRequest request = new LoginRequest();
        request.setEmail("nobody@example.com");
        request.setPassword("integration-test-pw");
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> login.login(request)).isInstanceOf(InvalidCredentialsException.class);

        // Against a real hash of the usual cost: BCrypt answers at once if the hash is malformed
        verify(bcrypt).matches(eq("integration-test-pw"), startsWith("$2a$10$"));
    }

    @Test
    void anAccountLockedDuringLoginGetsNoSession() {
        LoginRequest request = new LoginRequest();
        request.setEmail("finn@example.com");
        request.setPassword("integration-test-pw");
        // Active when first read, locked by the time its row is locked
        User active = User.builder().id(7L).email("finn@example.com").passwordHash("hash").isActive(true).build();
        User locked = User.builder().id(7L).email("finn@example.com").passwordHash("hash").isActive(false).build();
        when(users.findByEmail("finn@example.com")).thenReturn(Optional.of(active));
        when(users.lockById(7L)).thenReturn(Optional.of(locked));
        when(passwordEncoder.matches("integration-test-pw", "hash")).thenReturn(true);

        assertThatThrownBy(() -> service.login(request)).isInstanceOf(InvalidCredentialsException.class);
        verify(refreshTokens, never()).start(any());
    }
}
