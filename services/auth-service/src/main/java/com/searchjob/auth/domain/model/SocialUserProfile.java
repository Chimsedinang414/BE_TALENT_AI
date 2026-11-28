package com.searchjob.auth.domain.model;

/** Pure domain value object carrying verified claims returned by Google or Facebook OAuth2. */
public record SocialUserProfile(
        AuthProvider provider,
        String providerUserId,
        String email,
        String displayName,
        String avatarUrl,
        boolean emailVerified
) {}
