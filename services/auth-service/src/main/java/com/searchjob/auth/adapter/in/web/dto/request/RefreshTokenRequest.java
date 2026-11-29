package com.searchjob.auth.adapter.in.web.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public class RefreshTokenRequest {

    @NotBlank(message = "Refresh token is required")
    @Schema(description = "Refresh token nhận từ register/login/refresh, không phải access token. Dùng giá trị thật khi thử API.", example = "eyJhbGciOiJIUzI1NiJ9.example-refresh.signature")
    private String refreshToken;

    public RefreshTokenRequest() {}

    public RefreshTokenRequest(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String refreshToken;

        public Builder refreshToken(String refreshToken) { this.refreshToken = refreshToken; return this; }
        public RefreshTokenRequest build() { return new RefreshTokenRequest(refreshToken); }
    }

    public String getRefreshToken() { return refreshToken; }
    public void setRefreshToken(String refreshToken) { this.refreshToken = refreshToken; }
}
