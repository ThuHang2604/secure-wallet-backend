package com.ewallet.service;

import java.util.UUID;

/**
 * What admins do to other users' accounts. The admin's email always comes from the access token. Every
 * change and every refusal past validation is audited with the reason.
 */
public interface AdminService {
    /** Also ends all of the user's sessions. */
    void lockUser(String adminEmail, Long userId, String reason);

    /** Ended sessions stay ended: the user logs in again. */
    void unlockUser(String adminEmail, Long userId, String reason);

    /** Money can no longer move in or out. The owner can still log in and see it. */
    void lockWallet(String adminEmail, UUID walletId, String reason);

    void unlockWallet(String adminEmail, UUID walletId, String reason);
}
