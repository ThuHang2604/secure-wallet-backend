package com.ewallet.service.impl;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.ewallet.dto.ErrorCode;
import com.ewallet.entity.AuditAction;
import com.ewallet.entity.Role;
import com.ewallet.entity.User;
import com.ewallet.entity.Wallet;
import com.ewallet.exception.ApiException;
import com.ewallet.exception.NotFoundException;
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
    private final TransactionOperations transaction;
    private final AuditLog auditLog;
    private final RefreshTokens refreshTokens;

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
