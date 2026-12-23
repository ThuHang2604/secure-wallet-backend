package com.ewallet.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.entity.Role;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;

class AdminAccountSetupTest {

    private static final String USERNAME = "unit-admin";
    private static final String EMAIL = "unit-admin@example.com";
    private static final String PASSWORD = "unit-test-admin-pw";

    // The real registration rules, not a mock, so the test proves which values they refuse
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();

    private final UserRepository users = mock(UserRepository.class);
    private final WalletRepository wallets = mock(WalletRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final TransactionOperations transaction = mock(TransactionOperations.class);
    private final AuditLog auditLog = mock(AuditLog.class);

    @AfterAll
    static void closeValidation() {
        VALIDATION.close();
    }

    @AfterEach
    void nothingWasSaved() {
        verify(users, never()).save(any(User.class));
        verify(wallets, never()).save(any(Wallet.class));
        verifyNoInteractions(transaction, auditLog, passwordEncoder);
    }

    @Test
    void doesNothingWhenNoSettingIsGiven() {
        setup("", " ", null).run(null);

        verifyNoInteractions(users);
    }

    @Test
    void stopsTheStartWhenSomeSettingsAreMissing() {
        assertRefused(setup(USERNAME, "", PASSWORD), "ADMIN_EMAIL");
        assertRefused(setup("", EMAIL, " "), "ADMIN_USERNAME, ADMIN_PASSWORD");

        verifyNoInteractions(users);
    }

    @Test
    void changesNothingWhenAnAdminExists() {
        when(users.existsByRole(Role.ADMIN)).thenReturn(true);

        setup(USERNAME, EMAIL, PASSWORD).run(null);

        verify(users, never()).existsByUsernameIgnoringCase(any());
        verify(users, never()).existsByEmail(any());
    }

    @Test
    void stopsTheStartWhenTheSettingsBreakTheRegistrationRules() {
        assertRefused(setup("not a name!", EMAIL, PASSWORD), "letters, digits, dots");
        assertRefused(setup(USERNAME, "not-an-email", PASSWORD), "Invalid email format");
        assertRefused(setup(USERNAME, EMAIL, "short"), "Password must be between 8 and 72");

        verify(users, never()).existsByUsernameIgnoringCase(any());
    }

    @Test
    void stopsTheStartWhenTheUsernameIsTaken() {
        when(users.existsByUsernameIgnoringCase(USERNAME)).thenReturn(true);

        assertRefused(setup(USERNAME, EMAIL, PASSWORD), "ADMIN_USERNAME names an existing account");
    }

    @Test
    void stopsTheStartWhenTheEmailIsTaken() {
        when(users.existsByEmail(EMAIL)).thenReturn(true);

        // Upper case and spaces: the check sees the value normalized as registration would
        assertRefused(setup(USERNAME, " Unit-Admin@Example.com ", PASSWORD), "ADMIN_EMAIL names an existing account");
    }

    private AdminAccountSetup setup(String username, String email, String password) {
        return new AdminAccountSetup(users, wallets, passwordEncoder, transaction, auditLog,
                VALIDATION.getValidator(), username, email, password);
    }

    private void assertRefused(AdminAccountSetup setup, String expected) {
        assertThatThrownBy(() -> setup.run(null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expected)
                .message()
                .doesNotContain(USERNAME, EMAIL, PASSWORD, "not a name!", "not-an-email", "short",
                        "Unit-Admin@Example.com");
    }
}
