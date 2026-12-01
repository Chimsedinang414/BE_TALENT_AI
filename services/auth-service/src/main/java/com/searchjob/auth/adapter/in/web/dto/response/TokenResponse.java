package com.searchjob.auth.adapter.in.web.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

public class TokenResponse {
    @Schema(description = "JWT dùng cho nút Authorize; dán riêng token. Mặc định hết hạn sau 15 phút.", example = "eyJhbGciOiJIUzI1NiJ9.example-access.signature")
    private String accessToken;
    @Schema(description = "Token dùng trong body refresh/logout. Mặc định hết hạn sau 7 ngày.", example = "eyJhbGciOiJIUzI1NiJ9.example-refresh.signature")
    private String refreshToken;
    @Schema(description = "Kiểu xác thực HTTP.", example = "Bearer")
    private String tokenType = "Bearer";
    @Schema(description = "Thời hạn access token, đơn vị giây; phụ thuộc cấu hình.", example = "900")
    private long expiresInSeconds;

    public TokenResponse() {}

    public TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresInSeconds) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.tokenType = tokenType != null ? tokenType : "Bearer";
        this.expiresInSeconds = expiresInSeconds;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String accessToken;
        private String refreshToken;
        private String tokenType = "Bearer";
        private long expiresInSeconds;

        public Builder accessToken(String accessToken) { this.accessToken = accessToken; return this; }
        public Builder refreshToken(String refreshToken) { this.refreshToken = refreshToken; return this; }
        public Builder tokenType(String tokenType) { this.tokenType = tokenType; return this; }
        public Builder expiresInSeconds(long expiresInSeconds) { this.expiresInSeconds = expiresInSeconds; return this; }
        public TokenResponse build() { return new TokenResponse(accessToken, refreshToken, tokenType, expiresInSeconds); }
    }

    public String getAccessToken() { return accessToken; }
    public void setAccessToken(String accessToken) { this.accessToken = accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
    public String getTokenType() { return tokenType; }
    public void setTokenType(String tokenType) { this.tokenType = tokenType; }
    public long getExpiresInSeconds() { return expiresInSeconds; }
    public void setExpiresInSeconds(long expiresInSeconds) { this.expiresInSeconds = expiresInSeconds; }
}
