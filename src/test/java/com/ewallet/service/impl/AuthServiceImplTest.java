package com.ewallet.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.entity.User;
import com.ewallet.exception.ConflictException;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.AuditLog;
import com.ewallet.service.JwtService;
import com.ewallet.service.RefreshTokens;

class AuthServiceImplTest {

    private final UserRepository users = mock(UserRepository.class);
    private final AuthServiceImpl service = new AuthServiceImpl(users, mock(PasswordEncoder.class),
            mock(JwtService.class), mock(WalletRepository.class), TransactionOperations.withoutTransaction(),
            mock(AuditLog.class), mock(RefreshTokens.class));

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
}
