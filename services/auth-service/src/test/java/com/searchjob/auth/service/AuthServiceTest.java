package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.LoginRequest;
import com.searchjob.auth.dto.request.RegisterRequest;
import com.searchjob.auth.dto.response.AuthResponse;
import com.searchjob.auth.entity.RefreshToken;
import com.searchjob.auth.entity.Role;
import com.searchjob.auth.entity.RoleName;
import com.searchjob.auth.entity.User;
import com.searchjob.auth.entity.UserStatus;
import com.searchjob.auth.exception.AccountDisabledException;
import com.searchjob.auth.exception.EmailAlreadyExistsException;
import com.searchjob.auth.exception.InvalidCredentialsException;
import com.searchjob.auth.repository.RefreshTokenRepository;
import com.searchjob.auth.repository.RoleRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private RbacService rbacService;

    @Mock
    private TokenBlacklistService tokenBlacklistService;

    private AuthService authService;

    private User sampleUser;
    private Role sampleRole;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
            userRepository,
            roleRepository,
            refreshTokenRepository,
            passwordEncoder,
            jwtTokenProvider,
            rbacService,
            tokenBlacklistService
        );

        sampleRole = Role.builder()
            .id(1L)
            .name(RoleName.CANDIDATE)
            .description("Candidate role")
            .permissions(new HashSet<>())
            .build();

        sampleUser = User.builder()
            .id(UUID.randomUUID())
            .email("test@example.com")
            .displayName("Test User")
            .passwordHash("hashed_password_123")
            .status(UserStatus.ACTIVE)
            .emailVerified(false)
            .roles(new HashSet<>(Collections.singletonList(sampleRole)))
            .createdAt(Instant.now())
            .updatedAt(Instant.now())
            .build();
    }

    @Test
    @DisplayName("Should register successfully when valid input is provided")
    void should_register_successfully_when_valid_input() {
        // Arrange
        RegisterRequest request = RegisterRequest.builder()
            .email("test@example.com")
            .password("Password123")
            .displayName("Test User")
            .role(RoleName.CANDIDATE)
            .build();

        when(userRepository.existsByEmail("test@example.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123")).thenReturn("hashed_password_123");
        when(roleRepository.findByName(RoleName.CANDIDATE)).thenReturn(Optional.of(sampleRole));
        when(userRepository.save(any(User.class))).thenReturn(sampleUser);
        when(jwtTokenProvider.generateAccessToken(any(), any(), any(), any(), any())).thenReturn("mock_access_token");
        when(jwtTokenProvider.generateRefreshToken(any())).thenReturn("mock_refresh_token");
        when(jwtTokenProvider.getRefreshTokenExpirationMs()).thenReturn(604800000L);
        when(jwtTokenProvider.getAccessTokenExpirationSeconds()).thenReturn(900L);
        when(rbacService.getUserRoles(any(User.class))).thenReturn(Set.of("CANDIDATE"));
        when(rbacService.getUserPermissions(any(User.class))).thenReturn(Set.of("job_post:read"));

        // Act
        AuthResponse response = authService.register(request);

        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getUser().getEmail()).isEqualTo("test@example.com");
        assertThat(response.getTokens().getAccessToken()).isEqualTo("mock_access_token");
        assertThat(response.getTokens().getRefreshToken()).isEqualTo("mock_refresh_token");

        verify(userRepository).save(any(User.class));
        verify(refreshTokenRepository).save(any());
    }

    @Test
    @DisplayName("Should throw EmailAlreadyExistsException when duplicate email")
    void should_throw_email_already_exists_when_duplicate_email() {
        // Arrange
        RegisterRequest request = RegisterRequest.builder()
            .email("duplicate@example.com")
            .password("Password123")
            .displayName("Duplicate User")
            .build();

        when(userRepository.existsByEmail("duplicate@example.com")).thenReturn(true);

        // Act & Assert
        assertThatThrownBy(() -> authService.register(request))
            .isInstanceOf(EmailAlreadyExistsException.class)
            .hasMessageContaining("duplicate@example.com");

        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should login successfully when credentials are valid")
    void should_login_successfully_when_credentials_are_valid() {
        // Arrange
        LoginRequest request = LoginRequest.builder()
            .email("test@example.com")
            .password("Password123")
            .build();

        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("Password123", "hashed_password_123")).thenReturn(true);
        when(jwtTokenProvider.generateAccessToken(any(), any(), any(), any(), any())).thenReturn("mock_access_token");
        when(jwtTokenProvider.generateRefreshToken(any())).thenReturn("mock_refresh_token");
        when(jwtTokenProvider.getRefreshTokenExpirationMs()).thenReturn(604800000L);
        when(jwtTokenProvider.getAccessTokenExpirationSeconds()).thenReturn(900L);
        when(rbacService.getUserRoles(any(User.class))).thenReturn(Set.of("CANDIDATE"));
        when(rbacService.getUserPermissions(any(User.class))).thenReturn(Set.of("job_post:read"));

        // Act
        AuthResponse response = authService.login(request);

        // Assert
        assertThat(response).isNotNull();
        assertThat(response.getUser().getEmail()).isEqualTo("test@example.com");
        assertThat(response.getTokens().getAccessToken()).isEqualTo("mock_access_token");
        verify(refreshTokenRepository).save(any());
    }

    @Test
    @DisplayName("Should throw InvalidCredentialsException when password mismatches")
    void should_throw_invalid_credentials_when_password_mismatches() {
        // Arrange
        LoginRequest request = LoginRequest.builder()
            .email("test@example.com")
            .password("WrongPassword")
            .build();

        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(sampleUser));
        when(passwordEncoder.matches("WrongPassword", "hashed_password_123")).thenReturn(false);

        // Act & Assert
        assertThatThrownBy(() -> authService.login(request))
            .isInstanceOf(InvalidCredentialsException.class)
            .hasMessageContaining("Invalid email or password");
    }

    @Test
    @DisplayName("Should throw AccountDisabledException when user status is DISABLED")
    void should_throw_account_disabled_when_user_is_disabled() {
        // Arrange
        sampleUser.setStatus(UserStatus.DISABLED);
        LoginRequest request = LoginRequest.builder()
            .email("test@example.com")
            .password("Password123")
            .build();

        when(userRepository.findByEmail("test@example.com")).thenReturn(Optional.of(sampleUser));

        // Act & Assert
        assertThatThrownBy(() -> authService.login(request))
            .isInstanceOf(AccountDisabledException.class)
            .hasMessageContaining("disabled");
    }

    @Test
    @DisplayName("Should blacklist access token and revoke refresh token on logout")
    void should_blacklist_access_token_on_logout() {
        // Arrange
        String rawAccessToken = "mock_access_token";
        String rawRefreshToken = "mock_refresh_token";
        String tokenHash = JwtTokenProvider.hashToken(rawRefreshToken);

        RefreshToken storedToken = RefreshToken.builder()
            .id(UUID.randomUUID())
            .user(sampleUser)
            .tokenHash(tokenHash)
            .expiresAt(Instant.now().plusSeconds(3600))
            .build();

        when(jwtTokenProvider.getJtiFromToken(rawAccessToken)).thenReturn("mock-jti-123");
        when(jwtTokenProvider.getAccessTokenExpirationSeconds()).thenReturn(900L);
        when(refreshTokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(storedToken));

        // Act
        authService.logout(rawRefreshToken, rawAccessToken);

        // Assert
        verify(tokenBlacklistService).blacklistToken("mock-jti-123", 900L);
        verify(refreshTokenRepository).save(storedToken);
        assertThat(storedToken.isRevoked()).isTrue();
    }
}
