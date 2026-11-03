package com.searchjob.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.entity.RoleName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class SocialLoginRequest {

    @NotNull(message = "Social provider is required (GOOGLE or FACEBOOK)")
    @Schema(description = "Nhà cung cấp xác thực: GOOGLE hoặc FACEBOOK.", example = "GOOGLE")
    private AuthProvider provider;

    @NotBlank(message = "OAuth2 token is required")
    @Schema(description = "Google ID token hoặc Facebook access token hợp lệ lấy từ nhà cung cấp, không phải JWT của TalentAI.", example = "replace-with-provider-token")
    private String token;

    @Schema(description = "Vai trò cho tài khoản mới, mặc định CANDIDATE; không dùng để thay đổi quyền tài khoản đã có.", example = "CANDIDATE")
    private RoleName role = RoleName.CANDIDATE;

    public SocialLoginRequest() {}

    public SocialLoginRequest(AuthProvider provider, String token, RoleName role) {
        this.provider = provider;
        this.token = token;
        this.role = (role != null) ? role : RoleName.CANDIDATE;
    }

    public AuthProvider getProvider() {
        return provider;
    }

    public void setProvider(AuthProvider provider) {
        this.provider = provider;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public RoleName getRole() {
        return role;
    }

    public void setRole(RoleName role) {
        this.role = role;
    }
}
