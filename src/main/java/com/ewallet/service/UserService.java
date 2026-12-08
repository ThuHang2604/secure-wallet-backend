package com.ewallet.service;

import java.util.UUID;

import com.ewallet.dto.user.ChangePasswordRequest;
import com.ewallet.dto.user.ProfileResponse;
import com.ewallet.dto.user.UpdateProfileRequest;

/** What users do to their own account. The email always comes from the access token. */
public interface UserService {
    ProfileResponse getProfile(String email);

    ProfileResponse updateProfile(String email, UpdateProfileRequest request);

    /** Also ends every session but {@code currentSession}; all of them if that is null. */
    void changePassword(String email, ChangePasswordRequest request, UUID currentSession);
}
