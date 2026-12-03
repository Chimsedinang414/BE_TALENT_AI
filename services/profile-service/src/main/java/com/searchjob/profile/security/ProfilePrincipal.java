package com.searchjob.profile.security;

import io.jsonwebtoken.Claims;

public record ProfilePrincipal(String userId, Claims claims, String bearerToken) {
    public ProfilePrincipal(String userId, Claims claims) {
        this(userId, claims, null);
    }
}
