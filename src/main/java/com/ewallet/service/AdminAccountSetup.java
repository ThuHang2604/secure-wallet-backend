package com.ewallet.service;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.auth.RegisterRequest;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.Role;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.web.RequestIdFilter;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;

/**
 * Creates the first admin account from ADMIN_USERNAME, ADMIN_EMAIL and ADMIN_PASSWORD, because no
 * endpoint can create one. A runner rather than @PostConstruct: the container image build starts the
 * context without a database, and runners do not run there.
 */
@Component
@Slf4j
public class AdminAccountSetup implements ApplicationRunner {

    // There is no request at startup, but audit_events.request_id is required
    static final String REQUEST_ID = "startup";

    private final UserRepository users;
    private final WalletRepository wallets;
    private final PasswordEncoder passwordEncoder;
    private final TransactionOperations transaction;
    private final AuditLog auditLog;
    private final Validator validator;

    // Plain fields, so that no generated toString can print the password.
    // Log lines and exception messages name the variables and never quote these values
    private final String username;
    private final String email;
    private final String password;

    public AdminAccountSetup(UserRepository users, WalletRepository wallets, PasswordEncoder passwordEncoder,
            TransactionOperations transaction, AuditLog auditLog, Validator validator,
            @Value("${app.admin.username:}") String username,
            @Value("${app.admin.email:}") String email,
            @Value("${app.admin.password:}") String password) {
        this.users = users;
        this.wallets = wallets;
        this.passwordEncoder = passwordEncoder;
        this.transaction = transaction;
        this.auditLog = auditLog;
        this.validator = validator;
        this.username = username;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> missing = new ArrayList<>();
        if (isBlank(username)) {
            missing.add("ADMIN_USERNAME");
        }
        if (isBlank(email)) {
            missing.add("ADMIN_EMAIL");
        }
        if (isBlank(password)) {
            missing.add("ADMIN_PASSWORD");
        }
        if (missing.size() == 3) {
            return;
        }
        // A partial setting is a mistake; starting without the admin would hide it
        if (!missing.isEmpty()) {
            throw new IllegalStateException("The admin account needs " + String.join(", ", missing)
                    + " as well, or none of the ADMIN_ settings");
        }

        // Locked counts too: the settings must never become a way back into a locked account
        if (users.existsByRole(Role.ADMIN)) {
            log.info("An admin account exists, so the ADMIN_ settings were not used");
            return;
        }

        RegisterRequest request = new RegisterRequest();
        request.setUsername(username);
        request.setEmail(email);
        request.setPassword(password);
        // The messages are fixed texts, so they never contain the rejected values
        List<String> violations = validator.validate(request).stream()
                .map(ConstraintViolation::getMessage)
                .sorted()
                .toList();
        if (!violations.isEmpty()) {
            throw new IllegalStateException("The ADMIN_ settings break the registration rules: "
                    + String.join("; ", violations));
        }

        // Refused rather than promoted: the settings must not grant the role to someone else's account
        if (users.existsByUsernameIgnoringCase(request.getUsername())) {
            throw new IllegalStateException("ADMIN_USERNAME names an existing account, which is never changed");
        }
        if (users.existsByEmail(request.getEmail())) {
            throw new IllegalStateException("ADMIN_EMAIL names an existing account, which is never changed");
        }

        User admin = User.builder()
                .username(request.getUsername())
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .role(Role.ADMIN)
                .build();

        MDC.put(RequestIdFilter.ATTRIBUTE, REQUEST_ID);
        try {
            transaction.executeWithoutResult(status -> {
                users.save(admin);
                wallets.save(Wallet.openFor(admin));
                auditLog.success(AuditAction.REGISTER, admin.getId());
            });
        } finally {
            MDC.remove(RequestIdFilter.ATTRIBUTE);
        }
        log.info("Created the admin account with id {}", admin.getId());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
