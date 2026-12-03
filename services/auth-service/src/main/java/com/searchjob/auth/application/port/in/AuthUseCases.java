package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;

import java.util.UUID;

/** Inbound port for core local authentication, token lifecycle, and profile management use cases. */
public interface AuthUseCases {

    AuthResult register(RegisterCommand command);

    AuthResult login(LoginCommand command);

    TokenPair refreshToken(String rawRefreshToken);

    void logout(String rawRefreshToken, String rawAccessToken);

    default void logout(String rawRefreshToken) {
        logout(rawRefreshToken, null);
    }

    User getProfile(UUID userId);

    User updateProfile(UUID userId, UpdateMeCommand command);

    default User updateAvatar(UUID userId, String avatarUrl) {
        return getProfile(userId);
    }
}
