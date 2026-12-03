package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.domain.model.RefreshToken;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.TokenPair;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.service.TokenHashUtils;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/** Shared package-private helper issuing JWT/refresh token pairs and resolving default registration roles. */
final class TokenSessionIssuer {

    private final TokenProviderPort tokenProviderPort;
    private final RefreshTokenPersistencePort refreshTokenPort;
    private final RolePersistencePort rolePort;

    TokenSessionIssuer(
            TokenProviderPort tokenProviderPort,
            RefreshTokenPersistencePort refreshTokenPort,
            RolePersistencePort rolePort) {
        this.tokenProviderPort = tokenProviderPort;
        this.refreshTokenPort = refreshTokenPort;
        this.rolePort = rolePort;
    }

    TokenPair issueAndStoreTokens(User user) {
        Set<String> roles = user.extractRoleNames();
        Set<String> permissions = user.extractPermissionStrings();

        String accessToken = tokenProviderPort.generateAccessToken(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getAvatarUrl(),
                roles,
                permissions
        );

        String rawRefreshToken = tokenProviderPort.generateRefreshToken(user.getId());
        String tokenHash = TokenHashUtils.sha256Hex(rawRefreshToken);
        Instant expiresAt = Instant.now().plusMillis(tokenProviderPort.getRefreshTokenExpirationMs());

        refreshTokenPort.save(RefreshToken.issueForUser(user.getId(), tokenHash, expiresAt));

        return new TokenPair(
                accessToken,
                rawRefreshToken,
                "Bearer",
                tokenProviderPort.getAccessTokenExpirationSeconds()
        );
    }

    Role resolveOrCreateRegistrationRole(RoleName requestedRole) {
        RoleName assignedRole = User.sanitizeSelfAssignedRole(requestedRole);
        return rolePort.findByName(assignedRole)
                .orElseGet(() -> rolePort.save(new Role(
                        null,
                        assignedRole,
                        "Auto-provisioned " + assignedRole.name().toLowerCase() + " role",
                        new HashSet<>()
                )));
    }
}
