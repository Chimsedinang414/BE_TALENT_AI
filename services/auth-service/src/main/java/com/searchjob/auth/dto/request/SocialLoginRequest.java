package com.searchjob.auth.dto.request;

import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.entity.RoleName;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class SocialLoginRequest {

    @NotNull(message = "Social provider is required (GOOGLE or FACEBOOK)")
    private AuthProvider provider;

    @NotBlank(message = "OAuth2 token is required")
    private String token;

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
