package com.searchjob.auth.dto.response;

import com.searchjob.auth.entity.AuthProvider;

public class SocialUserProfile {

    private AuthProvider provider;
    private String providerUserId;
    private String email;
    private String displayName;
    private String avatarUrl;
    private boolean emailVerified;

    public SocialUserProfile() {}

    public SocialUserProfile(AuthProvider provider, String providerUserId, String email,
                             String displayName, String avatarUrl, boolean emailVerified) {
        this.provider = provider;
        this.providerUserId = providerUserId;
        this.email = email;
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.emailVerified = emailVerified;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private AuthProvider provider;
        private String providerUserId;
        private String email;
        private String displayName;
        private String avatarUrl;
        private boolean emailVerified = true;

        public Builder provider(AuthProvider provider) { this.provider = provider; return this; }
        public Builder providerUserId(String providerUserId) { this.providerUserId = providerUserId; return this; }
        public Builder email(String email) { this.email = email; return this; }
        public Builder displayName(String displayName) { this.displayName = displayName; return this; }
        public Builder avatarUrl(String avatarUrl) { this.avatarUrl = avatarUrl; return this; }
        public Builder emailVerified(boolean emailVerified) { this.emailVerified = emailVerified; return this; }

        public SocialUserProfile build() {
            return new SocialUserProfile(provider, providerUserId, email, displayName, avatarUrl, emailVerified);
        }
    }

    public AuthProvider getProvider() {
        return provider;
    }

    public void setProvider(AuthProvider provider) {
        this.provider = provider;
    }

    public String getProviderUserId() {
        return providerUserId;
    }

    public void setProviderUserId(String providerUserId) {
        this.providerUserId = providerUserId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public void setAvatarUrl(String avatarUrl) {
        this.avatarUrl = avatarUrl;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public void setEmailVerified(boolean emailVerified) {
        this.emailVerified = emailVerified;
    }
}
