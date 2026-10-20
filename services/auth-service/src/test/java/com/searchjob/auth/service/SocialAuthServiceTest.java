package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.SocialLoginRequest;
import com.searchjob.auth.dto.response.AuthResponse;
import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.dto.response.TokenResponse;
import com.searchjob.auth.dto.response.UserResponse;
import com.searchjob.auth.entity.*;
import com.searchjob.auth.exception.AccountDisabledException;
import com.searchjob.auth.repository.RoleRepository;
import com.searchjob.auth.repository.SocialAccountRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.service.social.SocialTokenVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SocialAuthServiceTest {

    @Mock
    private SocialAccountRepository socialAccountRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private AuthService authService;

    @Mock
    private SocialTokenVerifier googleVerifier;

    private SocialAuthService socialAuthService;

    private User sampleUser;
    private Role candidateRole;

    @BeforeEach
    void setUp() {
        when(googleVerifier.getProvider()).thenReturn(AuthProvider.GOOGLE);

        socialAuthService = new SocialAuthService(
            List.of(googleVerifier),
            socialAccountRepository,
            userRepository,
            roleRepository,
            authService
        );

        candidateRole = Role.builder()
            .id(1L)
            .name(RoleName.CANDIDATE)
            .description("Candidate role")
            .build();

        sampleUser = User.builder()
            .id(UUID.randomUUID())
            .email("google.user@example.com")
            .displayName("Google User")
            .avatarUrl("https://example.com/avatar.jpg")
            .status(UserStatus.ACTIVE)
            .emailVerified(true)
            .roles(new HashSet<>(Collections.singletonList(candidateRole)))
            .build();
    }

    @Test
    @DisplayName("should login successfully when social account is already linked")
    void should_login_when_social_account_already_linked() {
        SocialLoginRequest request = new SocialLoginRequest(AuthProvider.GOOGLE, "valid_google_token", RoleName.CANDIDATE);
        SocialUserProfile profile = SocialUserProfile.builder()
            .provider(AuthProvider.GOOGLE)
            .providerUserId("google_sub_123")
            .email("google.user@example.com")
            .displayName("Google User")
            .avatarUrl("https://example.com/avatar.jpg")
            .emailVerified(true)
            .build();

        SocialAccount socialAccount = SocialAccount.builder()
            .id(UUID.randomUUID())
            .user(sampleUser)
            .provider(AuthProvider.GOOGLE)
            .providerUserId("google_sub_123")
            .build();

        TokenResponse tokenResponse = TokenResponse.builder()
            .accessToken("access_token_123")
            .refreshToken("refresh_token_123")
            .tokenType("Bearer")
            .expiresInSeconds(900L)
            .build();

        UserResponse userResponse = UserResponse.builder()
            .id(sampleUser.getId())
            .email(sampleUser.getEmail())
            .displayName(sampleUser.getDisplayName())
            .build();

        when(googleVerifier.verify("valid_google_token")).thenReturn(profile);
        when(socialAccountRepository.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google_sub_123"))
            .thenReturn(Optional.of(socialAccount));
        when(authService.issueTokens(sampleUser)).thenReturn(tokenResponse);
        when(authService.mapToUserResponse(sampleUser)).thenReturn(userResponse);

        AuthResponse response = socialAuthService.loginWithSocial(request);

        assertThat(response).isNotNull();
        assertThat(response.getTokens().getAccessToken()).isEqualTo("access_token_123");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("should link social account when user exists by email but social account is not yet linked")
    void should_link_social_account_when_user_exists_by_email() {
        SocialLoginRequest request = new SocialLoginRequest(AuthProvider.GOOGLE, "valid_google_token", RoleName.CANDIDATE);
        SocialUserProfile profile = SocialUserProfile.builder()
            .provider(AuthProvider.GOOGLE)
            .providerUserId("google_sub_999")
            .email("google.user@example.com")
            .displayName("Google User")
            .emailVerified(true)
            .build();

        TokenResponse tokenResponse = TokenResponse.builder()
            .accessToken("access_token_link")
            .build();

        UserResponse userResponse = UserResponse.builder()
            .id(sampleUser.getId())
            .email(sampleUser.getEmail())
            .build();

        when(googleVerifier.verify("valid_google_token")).thenReturn(profile);
        when(socialAccountRepository.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google_sub_999"))
            .thenReturn(Optional.empty());
        when(userRepository.findByEmail("google.user@example.com")).thenReturn(Optional.of(sampleUser));
        when(userRepository.save(any(User.class))).thenReturn(sampleUser);
        when(authService.issueTokens(sampleUser)).thenReturn(tokenResponse);
        when(authService.mapToUserResponse(sampleUser)).thenReturn(userResponse);

        AuthResponse response = socialAuthService.loginWithSocial(request);

        assertThat(response).isNotNull();
        verify(socialAccountRepository).save(any(SocialAccount.class));
        verify(userRepository).save(sampleUser);
    }

    @Test
    @DisplayName("should register new user when neither social account nor user exists")
    void should_register_new_user_when_no_prior_account() {
        SocialLoginRequest request = new SocialLoginRequest(AuthProvider.GOOGLE, "new_google_token", RoleName.CANDIDATE);
        SocialUserProfile profile = SocialUserProfile.builder()
            .provider(AuthProvider.GOOGLE)
            .providerUserId("google_sub_fresh")
            .email("fresh@example.com")
            .displayName("Fresh User")
            .emailVerified(true)
            .build();

        TokenResponse tokenResponse = TokenResponse.builder()
            .accessToken("fresh_jwt")
            .build();

        UserResponse userResponse = UserResponse.builder()
            .id(UUID.randomUUID())
            .email("fresh@example.com")
            .build();

        when(googleVerifier.verify("new_google_token")).thenReturn(profile);
        when(socialAccountRepository.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "google_sub_fresh"))
            .thenReturn(Optional.empty());
        when(userRepository.findByEmail("fresh@example.com")).thenReturn(Optional.empty());
        when(roleRepository.findByName(RoleName.CANDIDATE)).thenReturn(Optional.of(candidateRole));
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(authService.issueTokens(any(User.class))).thenReturn(tokenResponse);
        when(authService.mapToUserResponse(any(User.class))).thenReturn(userResponse);

        AuthResponse response = socialAuthService.loginWithSocial(request);

        assertThat(response).isNotNull();
        verify(userRepository).save(any(User.class));
        verify(socialAccountRepository).save(any(SocialAccount.class));
    }

    @Test
    @DisplayName("should throw AccountDisabledException when user status is DISABLED")
    void should_throw_when_user_is_disabled() {
        sampleUser.setStatus(UserStatus.DISABLED);
        SocialLoginRequest request = new SocialLoginRequest(AuthProvider.GOOGLE, "token", RoleName.CANDIDATE);
        SocialUserProfile profile = SocialUserProfile.builder()
            .provider(AuthProvider.GOOGLE)
            .providerUserId("sub_disabled")
            .email("google.user@example.com")
            .build();

        SocialAccount socialAccount = SocialAccount.builder()
            .user(sampleUser)
            .provider(AuthProvider.GOOGLE)
            .providerUserId("sub_disabled")
            .build();

        when(googleVerifier.verify("token")).thenReturn(profile);
        when(socialAccountRepository.findByProviderAndProviderUserId(AuthProvider.GOOGLE, "sub_disabled"))
            .thenReturn(Optional.of(socialAccount));

        assertThatThrownBy(() -> socialAuthService.loginWithSocial(request))
            .isInstanceOf(AccountDisabledException.class);
    }
}
