package com.ewallet.service;

import java.util.UUID;

import com.ewallet.dto.admin.AdminAuditPage;
import com.ewallet.dto.admin.AdminTransactionPage;
import com.ewallet.dto.admin.AdminUserPage;
import com.ewallet.entity.AuditAction;

/**
 * What admins do to other users' accounts. The admin's email always comes from the access token. Every
 * change and every refusal past validation is audited with the reason.
 */
public interface AdminService {
    /**
     * Reads are not audited.
     *
     * @param query part of the username or email, ignoring case; empty lists everyone
     */
    AdminUserPage listUsers(String query, int page, int size);

    /**
     * Reads are not audited. Both filters must match; with neither, every transaction is listed.
     *
     * @param reference the exact reference, ignoring case; null or blank means no filter
     * @param userId    a user who sent or received the money, top-ups included; null means no filter
     */
    AdminTransactionPage listTransactions(String reference, Long userId, int page, int size);

    /**
     * Reads are not audited. Both filters must match; with neither, every event is listed. Newest first.
     *
     * @param userId a user who acted or was acted on; null means no filter
     * @param action null means no filter
     */
    AdminAuditPage listAuditEvents(Long userId, AuditAction action, int page, int size);

    /** Also ends all of the user's sessions. */
    void lockUser(String adminEmail, Long userId, String reason);

    /** Ended sessions stay ended: the user logs in again. */
    void unlockUser(String adminEmail, Long userId, String reason);

    /** Money can no longer move in or out. The owner can still log in and see it. */
    void lockWallet(String adminEmail, UUID walletId, String reason);

    void unlockWallet(String adminEmail, UUID walletId, String reason);
}
