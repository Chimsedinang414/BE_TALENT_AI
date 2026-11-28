package com.searchjob.auth.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Pure domain entity linking an external OAuth2 provider account to a local user. */
public class SocialAccount {

    private UUID id;
    private UUID userId;
    private AuthProvider provider;
    private String providerUserId;
    private Instant createdAt;

    public SocialAccount() {
    }

    public SocialAccount(UUID id, UUID userId, AuthProvider provider, String providerUserId, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.provider = provider;
        this.providerUserId = providerUserId;
        this.createdAt = createdAt;
    }

    public static SocialAccount link(UUID userId, AuthProvider provider, String providerUserId) {
        return new SocialAccount(null, userId, provider, providerUserId, null);
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public AuthProvider getProvider() { return provider; }
    public void setProvider(AuthProvider provider) { this.provider = provider; }
    public String getProviderUserId() { return providerUserId; }
    public void setProviderUserId(String providerUserId) { this.providerUserId = providerUserId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
