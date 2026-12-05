package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.in.SocialAuthUseCase;
import com.searchjob.auth.application.port.in.SocialLoginCommand;
import com.searchjob.auth.application.port.out.RefreshTokenPersistencePort;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.SocialAccountPersistencePort;
import com.searchjob.auth.application.port.out.SocialTokenVerifierPort;
import com.searchjob.auth.application.port.out.TokenProviderPort;
import com.searchjob.auth.application.port.out.TransactionPort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.exception.SocialAuthException;
import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.AuthResult;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.SocialAccount;
import com.searchjob.auth.domain.model.SocialUserProfile;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.service.EmailNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Pure Java application service authenticating and auto-linking users via OAuth2 providers. */
public class SocialAuthApplicationService implements SocialAuthUseCase {

    private static final Logger log = LoggerFactory.getLogger(SocialAuthApplicationService.class);

    private final Map<AuthProvider, SocialTokenVerifierPort> verifiers = new EnumMap<>(AuthProvider.class);
    private final SocialAccountPersistencePort socialAccountPort;
    private final UserPersistencePort userPort;
    private final TransactionPort transactionPort;
    private final TokenSessionIssuer sessionIssuer;

    public SocialAuthApplicationService(
            List<SocialTokenVerifierPort> verifierList,
            SocialAccountPersistencePort socialAccountPort,
            UserPersistencePort userPort,
            RolePersistencePort rolePort,
            RefreshTokenPersistencePort refreshTokenPort,
            TokenProviderPort tokenProviderPort,
            TransactionPort transactionPort) {
        if (verifierList != null) {
            for (SocialTokenVerifierPort verifier : verifierList) {
                this.verifiers.put(verifier.getProvider(), verifier);
            }
        }
        this.socialAccountPort = socialAccountPort;
        this.userPort = userPort;
        this.transactionPort = transactionPort;
        this.sessionIssuer = new TokenSessionIssuer(tokenProviderPort, refreshTokenPort, rolePort);
    }

    @Override
    public AuthResult loginWithSocial(SocialLoginCommand command) {
        return TransactionSupport.inTransaction(transactionPort, () -> {
            SocialTokenVerifierPort verifier = verifiers.get(command.provider());
            if (verifier == null) {
                throw new SocialAuthException("Unsupported authentication provider: " + command.provider());
            }

            SocialUserProfile profile = verifier.verify(command.token());
            log.info("[SocialAuth] Verified {} token for email: {}, providerUserId: {}",
                    command.provider(), EmailNormalizer.mask(profile.email()), profile.providerUserId());

            User user = resolveOrProvisionSocialUser(command, profile);
            return new AuthResult(user, sessionIssuer.issueAndStoreTokens(user));
        });
    }

    private User resolveOrProvisionSocialUser(SocialLoginCommand command, SocialUserProfile profile) {
        Optional<SocialAccount> existingSocial = socialAccountPort
                .findByProviderAndProviderUserId(profile.provider(), profile.providerUserId());

        if (existingSocial.isPresent()) {
            User linkedUser = userPort.findById(existingSocial.get().getUserId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "User not found with id: " + existingSocial.get().getUserId()));
            linkedUser.assertActive("Your account has been disabled");
            if (linkedUser.updateAvatarIfAbsent(profile.avatarUrl())) {
                return userPort.save(linkedUser);
            }
            return linkedUser;
        }

        Optional<User> existingByEmail = userPort.findByEmail(profile.email());
        if (existingByEmail.isPresent()) {
            User existingUser = existingByEmail.get();
            existingUser.assertActive("Your account has been disabled");

            socialAccountPort.save(SocialAccount.link(
                    existingUser.getId(), profile.provider(), profile.providerUserId()));
            existingUser.linkSocialDefaults(profile.avatarUrl());
            User saved = userPort.save(existingUser);
            log.info("[SocialAuth] Linked {} account to existing user id={}", profile.provider(), saved.getId());
            return saved;
        }

        Role role = sessionIssuer.resolveOrCreateRegistrationRole(command.role());
        User createdUser = userPort.save(User.registerSocial(
                profile.email(), profile.displayName(), profile.avatarUrl(), role));
        socialAccountPort.save(SocialAccount.link(
                createdUser.getId(), profile.provider(), profile.providerUserId()));

        log.info("[SocialAuth] Created new user id={} via {}", createdUser.getId(), profile.provider());
        return createdUser;
    }
}
