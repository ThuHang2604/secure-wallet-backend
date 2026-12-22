package com.ewallet.service;

/**
 * What admins do to other users' accounts. The admin's email always comes from the access token. Every
 * change and every refusal past validation is audited with the reason.
 */
public interface AdminService {
    /** Also ends all of the user's sessions. */
    void lockUser(String adminEmail, Long userId, String reason);

    /** Ended sessions stay ended: the user logs in again. */
    void unlockUser(String adminEmail, Long userId, String reason);
}
