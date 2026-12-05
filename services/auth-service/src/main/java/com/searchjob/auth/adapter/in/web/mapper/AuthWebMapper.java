package com.searchjob.auth.adapter.in.web.mapper;

import com.searchjob.auth.adapter.in.web.dto.request.ChangePasswordRequest;
import com.searchjob.auth.adapter.in.web.dto.request.LoginRequest;
import com.searchjob.auth.adapter.in.web.dto.request.RegisterRequest;
import com.searchjob.auth.adapter.in.web.dto.request.ResetPasswordRequest;
import com.searchjob.auth.adapter.in.web.dto.request.SocialLoginRequest;
import com.searchjob.auth.adapter.in.web.dto.request.UpdateMeRequest;
import com.searchjob.auth.adapter.in.web.dto.response.AuthResponse;
import com.searchjob.auth.adapter.in.web.dto.response.TokenResponse;
import com.searchjob.auth.adapter.in.web.dto.response.UserResponse;
import com.searchjob.auth.application.port.in.ChangePasswordCommand;
import com.searchjob.auth.application.port.in.LoginCommand;
import com.searchjob.auth.application.port.in.RegisterCommand;
import com.searchjob.auth.application.port.in.ResetPasswordCommand;
import com.searchjob.auth.application.port.in.SocialLoginCommand;
import com.searchjob.auth.application.port.in.UpdateMeCommand;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import org.springframework.stereotype.Component;

/** Translates HTTP DTOs to application commands and pure domain results to API response DTOs. */
@Component
public class AuthWebMapper {

    public RegisterCommand toCommand(RegisterRequest request) {
        return new RegisterCommand(
                request.getEmail(),
                request.getPassword(),
                request.getDisplayName(),
                request.getRole()
        );
    }

    public LoginCommand toCommand(LoginRequest request) {
        return toCommand(request, null);
    }

    public LoginCommand toCommand(LoginRequest request, String clientIp) {
        return new LoginCommand(request.getEmail(), request.getPassword(), clientIp);
    }

    public SocialLoginCommand toCommand(SocialLoginRequest request) {
        return new SocialLoginCommand(request.getProvider(), request.getToken(), request.getRole());
    }

    public UpdateMeCommand toCommand(UpdateMeRequest request) {
        return new UpdateMeCommand(request.fullName(), request.phone(), request.address());
    }

    public ChangePasswordCommand toCommand(ChangePasswordRequest request) {
        return new ChangePasswordCommand(
                request.getCurrentPassword(),
                request.getNewPassword(),
                request.getConfirmPassword()
        );
    }

    public ResetPasswordCommand toCommand(ResetPasswordRequest request) {
        return new ResetPasswordCommand(
                request.getToken(),
                request.getNewPassword(),
                request.getConfirmPassword()
        );
    }

    public AuthResponse toAuthResponse(AuthResult result) {
        return new AuthResponse(toUserResponse(result.user()), toTokenResponse(result.tokens()));
    }

    public TokenResponse toTokenResponse(TokenPair tokens) {
        return new TokenResponse(
                tokens.accessToken(),
                tokens.refreshToken(),
                tokens.tokenType(),
                tokens.expiresInSeconds()
        );
    }

    public UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                user.getPhone(),
                user.getAddress(),
                user.getStatus(),
                user.isEmailVerified(),
                user.extractRoleNames(),
                user.extractPermissionStrings(),
                user.getCreatedAt()
        );
    }
}
