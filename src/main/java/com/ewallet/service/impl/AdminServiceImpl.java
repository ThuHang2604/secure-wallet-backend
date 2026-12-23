package com.ewallet.service.impl;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.ErrorCode;
import com.ewallet.dto.admin.AdminAuditItem;
import com.ewallet.dto.admin.AdminAuditPage;
import com.ewallet.dto.admin.AdminTransactionItem;
import com.ewallet.dto.admin.AdminTransactionPage;
import com.ewallet.dto.admin.AdminUserItem;
import com.ewallet.dto.admin.AdminUserPage;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.Role;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.NotFoundException;
import com.ewallet.repository.AuditEventRepository;
import com.ewallet.repository.TransactionRepository;
import com.ewallet.repository.UserRepository;
import com.ewallet.repository.WalletRepository;
import com.ewallet.service.AdminService;
import com.ewallet.service.AuditLog;
import com.ewallet.service.RefreshTokens;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminServiceImpl implements AdminService {

    private final UserRepository users;
    private final WalletRepository wallets;
    private final TransactionRepository transactions;
    private final AuditEventRepository auditEvents;
    private final TransactionOperations transaction;
    private final AuditLog auditLog;
    private final RefreshTokens refreshTokens;

    // An email address is at most 254 characters, so a longer query can match nothing
    private static final int MAX_QUERY_LENGTH = 254;
    private static final int MAX_REFERENCE_LENGTH = 32;
    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cc}");

    // The query is never logged: it can be an email address
    @Override
    public AdminUserPage listUsers(String query, int page, int size) {
        PageRequest pageRequest = Paging.of(page, size);
        String text = query.strip();
        if (text.length() > MAX_QUERY_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "query must be at most " + MAX_QUERY_LENGTH + " characters");
        }
        // PostgreSQL cannot store NUL, so it would otherwise fail inside the database as a 500
        if (CONTROL_CHARACTER.matcher(text).find()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "query must not contain control characters");
        }
        Page<AdminUserItem> result = users.searchForAdmin(text, pageRequest);
        return new AdminUserPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public AdminTransactionPage listTransactions(String reference, Long userId, int page, int size) {
        PageRequest pageRequest = Paging.of(page, size);
        String code = reference == null ? "" : reference.strip();
        // The column holds 32 characters, so a longer reference can match nothing
        if (code.length() > MAX_REFERENCE_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR,
                    "reference must be at most " + MAX_REFERENCE_LENGTH + " characters");
        }
        if (CONTROL_CHARACTER.matcher(code).find()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "reference must not contain control characters");
        }
        // Stored references are upper case; ROOT so that a Turkish default locale cannot turn i into İ
        String filter = code.isEmpty() ? null : code.toUpperCase(Locale.ROOT);
        Page<AdminTransactionItem> result = transactions.findForAdmin(filter, userId, pageRequest)
                .map(AdminTransactionItem::from);
        return new AdminTransactionPage(result.getContent(), page, size, result.getTotalElements(),
                result.getTotalPages());
    }

    @Override
    public AdminAuditPage listAuditEvents(Long userId, AuditAction action, int page, int size) {
        PageRequest pageRequest = Paging.of(page, size);
        Page<AdminAuditItem> result = auditEvents.findForAdmin(userId, action, pageRequest).map(AdminAuditItem::from);
        return new AdminAuditPage(result.getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public void lockUser(String adminEmail, Long userId, String reason) {
        setActive(adminEmail, userId, reason, false);
    }

    @Override
    public void unlockUser(String adminEmail, Long userId, String reason) {
        setActive(adminEmail, userId, reason, true);
    }

    @Override
    public void lockWallet(String adminEmail, UUID walletId, String reason) {
        audited(AuditAction.WALLET_LOCK, adminEmail, reason, () -> lockWalletRow(walletId), Wallet::getUser,
                Wallet::lock);
    }

    @Override
    public void unlockWallet(String adminEmail, UUID walletId, String reason) {
        audited(AuditAction.WALLET_UNLOCK, adminEmail, reason, () -> lockWalletRow(walletId), Wallet::getUser,
                Wallet::unlock);
    }

    // The same row lock transfers and top-ups take, so a lock cannot interleave with moving money
    private Wallet lockWalletRow(UUID walletId) {
        return wallets.findIdByPublicId(walletId).flatMap(wallets::lockById)
                .orElseThrow(() -> new NotFoundException("Wallet not found"));
    }

    private void setActive(String adminEmail, Long userId, String reason, boolean active) {
        audited(active ? AuditAction.USER_UNLOCK : AuditAction.USER_LOCK, adminEmail, reason,
                () -> users.lockById(userId).orElseThrow(() -> new NotFoundException("User not found")),
                user -> user,
                user -> {
                    if (user.getIsActive() == active) {
                        throw new ApiException(ErrorCode.STATE_UNCHANGED,
                                active ? "The account is not locked" : "The account is already locked");
                    }
                    user.setIsActive(active);
                    if (!active) {
                        refreshTokens.revokeOthers(user.getId(), null);
                    }
                });
    }

    /**
     * Locks the target's row, refuses an owner who is not a plain user, then applies the change. The
     * change and its audit record commit together; a refusal is recorded after the rollback.
     */
    private <T> void audited(AuditAction action, String adminEmail, String reason, Supplier<T> lock,
            Function<T, User> ownerOf, Consumer<T> change) {
        Long adminId = users.findIdByEmail(adminEmail).orElseThrow();
        // Stays null if the target is not found: the column has a foreign key, so a made-up id
        // would make the failure record itself fail, and adminFailure would drop it silently
        AtomicReference<Long> targetId = new AtomicReference<>();
        try {
            transaction.executeWithoutResult(status -> {
                // Locked before any check, so concurrent requests see each other's result
                T target = lock.get();
                User owner = ownerOf.apply(target);
                targetId.set(owner.getId());
                // Also stops admins acting on themselves or on each other
                if (owner.getRole() != Role.USER) {
                    throw new ApiException(ErrorCode.ADMIN_TARGET, "Admin accounts cannot be changed here");
                }
                change.accept(target);
                auditLog.adminSuccess(action, adminId, owner.getId(), reason);
            });
        } catch (RuntimeException e) {
            auditLog.adminFailure(action, adminId, targetId.get(), reason);
            throw e;
        }
    }
}
