package com.searchjob.auth.dto.response;

public class AuthResponse {
    private UserResponse user;
    private TokenResponse tokens;

    public AuthResponse() {}

    public AuthResponse(UserResponse user, TokenResponse tokens) {
        this.user = user;
        this.tokens = tokens;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private UserResponse user;
        private TokenResponse tokens;

        public Builder user(UserResponse user) {
            this.user = user;
            return this;
        }

        public Builder tokens(TokenResponse tokens) {
            this.tokens = tokens;
            return this;
        }

        public AuthResponse build() {
            return new AuthResponse(user, tokens);
        }
    }

    public UserResponse getUser() {
        return user;
    }

    public void setUser(UserResponse user) {
        this.user = user;
    }

    public TokenResponse getTokens() {
        return tokens;
    }

    public void setTokens(TokenResponse tokens) {
        this.tokens = tokens;
    }
}
