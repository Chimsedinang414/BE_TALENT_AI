package com.searchjob.profile.application.port.out;

import java.util.Optional;

/**
 * Outbound port synchronizing candidate avatar URLs with the identity provider (auth-service).
 */
public interface AuthAvatarSyncPort {

    /**
     * Best-effort fetch of the candidate's avatar URL from auth-service using their bearer token.
     */
    Optional<String> fetchAvatarUrl(String bearerToken);

    /**
     * Best-effort update (or clearing when {@code avatarUrl} is null) of the candidate's avatar URL in auth-service.
     */
    void syncAvatarUrl(String bearerToken, String avatarUrl);
}
