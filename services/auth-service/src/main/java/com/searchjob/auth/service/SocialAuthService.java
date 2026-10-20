package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.SocialLoginRequest;
import com.searchjob.auth.dto.response.AuthResponse;
import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.dto.response.TokenResponse;
import com.searchjob.auth.entity.*;
import com.searchjob.auth.exception.AccountDisabledException;
import com.searchjob.auth.exception.SocialAuthException;
import com.searchjob.auth.repository.RoleRepository;
import com.searchjob.auth.repository.SocialAccountRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.service.social.SocialTokenVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class SocialAuthService {

    private static final Logger log = LoggerFactory.getLogger(SocialAuthService.class);

    private final Map<AuthProvider, SocialTokenVerifier> verifiers = new EnumMap<>(AuthProvider.class);
    private final SocialAccountRepository socialAccountRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuthService authService;

    public SocialAuthService(
        List<SocialTokenVerifier> verifierList,
        SocialAccountRepository socialAccountRepository,
        UserRepository userRepository,
        RoleRepository roleRepository,
        AuthService authService
    ) {
        for (SocialTokenVerifier verifier : verifierList) {
            this.verifiers.put(verifier.getProvider(), verifier);
        }
        this.socialAccountRepository = socialAccountRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.authService = authService;
    }

    @Transactional
    public AuthResponse loginWithSocial(SocialLoginRequest request) {
        SocialTokenVerifier verifier = verifiers.get(request.getProvider());
        if (verifier == null) {
            throw new SocialAuthException("Unsupported authentication provider: " + request.getProvider());
        }

        // 1. Verify token with OAuth2 provider
        SocialUserProfile profile = verifier.verify(request.getToken());
        log.info("[SocialAuth] Verified {} token for email: {}, providerUserId: {}",
            request.getProvider(), profile.getEmail(), profile.getProviderUserId());

        // 2. Check if social account is already linked
        Optional<SocialAccount> existingSocialAccount = socialAccountRepository
            .findByProviderAndProviderUserId(profile.getProvider(), profile.getProviderUserId());

        User user;
        if (existingSocialAccount.isPresent()) {
            user = existingSocialAccount.get().getUser();
            if (user.getStatus() == UserStatus.DISABLED) {
                throw new AccountDisabledException("Your account has been disabled");
            }

            // Update avatar if currently empty
            if (user.getAvatarUrl() == null && profile.getAvatarUrl() != null) {
                user.setAvatarUrl(profile.getAvatarUrl());
                User saved = userRepository.save(user);
                if (saved != null) {
                    user = saved;
                }
            }
        } else {
            // 3. Check if user with this email already exists
            Optional<User> existingUserByEmail = userRepository.findByEmail(profile.getEmail());

            if (existingUserByEmail.isPresent()) {
                user = existingUserByEmail.get();
                if (user.getStatus() == UserStatus.DISABLED) {
                    throw new AccountDisabledException("Your account has been disabled");
                }

                // Link social account to existing user
                SocialAccount newSocialAccount = SocialAccount.builder()
                    .user(user)
                    .provider(profile.getProvider())
                    .providerUserId(profile.getProviderUserId())
                    .build();
                socialAccountRepository.save(newSocialAccount);

                if (!user.isEmailVerified()) {
                    user.setEmailVerified(true);
                }
                if (user.getAvatarUrl() == null && profile.getAvatarUrl() != null) {
                    user.setAvatarUrl(profile.getAvatarUrl());
                }
                User saved = userRepository.save(user);
                if (saved != null) {
                    user = saved;
                }
                log.info("[SocialAuth] Linked {} account to existing user id={}", profile.getProvider(), user.getId());
            } else {
                // 4. Register brand new user
                RoleName assignedRole = (request.getRole() != null) ? request.getRole() : RoleName.CANDIDATE;
                if (assignedRole == RoleName.ADMIN) {
                    assignedRole = RoleName.CANDIDATE;
                }

                Role role = roleRepository.findByName(assignedRole)
                    .orElseGet(() -> roleRepository.save(
                        Role.builder()
                            .name(RoleName.CANDIDATE)
                            .description("Default candidate role")
                            .build()
                    ));

                User newUser = User.builder()
                    .email(profile.getEmail())
                    .displayName(profile.getDisplayName() != null ? profile.getDisplayName() : "Social User")
                    .avatarUrl(profile.getAvatarUrl())
                    .passwordHash(null)
                    .status(UserStatus.ACTIVE)
                    .emailVerified(true)
                    .roles(new HashSet<>(Collections.singletonList(role)))
                    .build();

                user = userRepository.save(newUser);

                SocialAccount socialAccount = SocialAccount.builder()
                    .user(user)
                    .provider(profile.getProvider())
                    .providerUserId(profile.getProviderUserId())
                    .build();
                socialAccountRepository.save(socialAccount);

                log.info("[SocialAuth] Created new user id={} via {}", user.getId(), profile.getProvider());
            }
        }

        // 5. Issue platform JWT access & refresh tokens
        TokenResponse tokens = authService.issueTokens(user);

        return AuthResponse.builder()
            .user(authService.mapToUserResponse(user))
            .tokens(tokens)
            .build();
    }
}
