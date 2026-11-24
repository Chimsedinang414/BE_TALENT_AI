package com.searchjob.auth.service;

import com.searchjob.auth.dto.request.LoginRequest;
import com.searchjob.auth.dto.request.RefreshTokenRequest;
import com.searchjob.auth.dto.request.RegisterRequest;
import com.searchjob.auth.dto.request.UpdateMeRequest;
import com.searchjob.auth.dto.response.AuthResponse;
import com.searchjob.auth.dto.response.TokenResponse;
import com.searchjob.auth.dto.response.UserResponse;
import com.searchjob.auth.entity.*;
import com.searchjob.auth.exception.*;
import com.searchjob.auth.repository.RefreshTokenRepository;
import com.searchjob.auth.repository.RoleRepository;
import com.searchjob.auth.repository.UserRepository;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final RbacService rbacService;
    private final TokenBlacklistService tokenBlacklistService;

    public AuthService(
        UserRepository userRepository,
        RoleRepository roleRepository,
        RefreshTokenRepository refreshTokenRepository,
        PasswordEncoder passwordEncoder,
        JwtTokenProvider jwtTokenProvider,
        RbacService rbacService,
        TokenBlacklistService tokenBlacklistService
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.rbacService = rbacService;
        this.tokenBlacklistService = tokenBlacklistService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new EmailAlreadyExistsException("An account with email " + request.getEmail() + " already exists");
        }

        RoleName assignedRoleName = (request.getRole() != null) ? request.getRole() : RoleName.CANDIDATE;
        if (assignedRoleName == RoleName.ADMIN) {
            assignedRoleName = RoleName.CANDIDATE;
        }

        Role role = roleRepository.findByName(assignedRoleName)
            .orElseGet(() -> roleRepository.save(
                Role.builder()
                    .name(RoleName.CANDIDATE)
                    .description("Default candidate role")
                    .build()
            ));

        User user = User.builder()
            .email(request.getEmail().trim().toLowerCase())
            .passwordHash(passwordEncoder.encode(request.getPassword()))
            .displayName(request.getDisplayName().trim())
            .status(UserStatus.ACTIVE)
            .emailVerified(false)
            .roles(new HashSet<>(Collections.singletonList(role)))
            .build();

        User savedUser = userRepository.save(user);
        log.info("[Registration] New user registered successfully: id={}, email={}", savedUser.getId(), savedUser.getEmail());

        TokenResponse tokenResponse = issueAndStoreTokens(savedUser);
        return AuthResponse.builder()
            .user(mapToUserResponse(savedUser))
            .tokens(tokenResponse)
            .build();
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String email = request.getEmail().trim().toLowerCase();
        User user = userRepository.findByEmail(email)
            .orElseThrow(() -> new InvalidCredentialsException("Invalid email or password"));

        if (user.getStatus() == UserStatus.DISABLED) {
            throw new AccountDisabledException("Your account has been disabled");
        }

        if (user.getPasswordHash() == null) {
            throw new InvalidCredentialsException("Account was registered using a social provider. Please sign in with Google or Facebook, or reset your password.");
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException("Invalid email or password");
        }

        log.info("[Login] User authenticated successfully: id={}, email={}", user.getId(), user.getEmail());

        TokenResponse tokenResponse = issueAndStoreTokens(user);
        return AuthResponse.builder()
            .user(mapToUserResponse(user))
            .tokens(tokenResponse)
            .build();
    }

    @Transactional
    public TokenResponse refreshToken(RefreshTokenRequest request) {
        String rawRefreshToken = request.getRefreshToken();

        if (!jwtTokenProvider.validateToken(rawRefreshToken)) {
            throw new RefreshTokenInvalidException("Refresh token is invalid or expired");
        }

        String tokenHash = JwtTokenProvider.hashToken(rawRefreshToken);
        RefreshToken storedToken = refreshTokenRepository.findByTokenHash(tokenHash)
            .orElseThrow(() -> new RefreshTokenInvalidException("Refresh token not recognized"));

        if (storedToken.isRevoked()) {
            refreshTokenRepository.revokeAllByUserId(storedToken.getUser().getId());
            throw new RefreshTokenInvalidException("Refresh token has already been revoked");
        }

        if (storedToken.isExpired()) {
            throw new RefreshTokenInvalidException("Refresh token has expired");
        }

        storedToken.setRevokedAt(Instant.now());
        refreshTokenRepository.save(storedToken);

        User user = storedToken.getUser();
        if (user.getStatus() == UserStatus.DISABLED) {
            throw new AccountDisabledException("User account is disabled");
        }

        return issueAndStoreTokens(user);
    }

    @Transactional
    public void logout(String rawRefreshToken, String rawAccessToken) {
        // Blacklist the current access token in Redis so the Gateway rejects it immediately
        if (rawAccessToken != null && !rawAccessToken.isBlank()) {
            try {
                String jti = jwtTokenProvider.getJtiFromToken(rawAccessToken);
                long ttlSeconds = jwtTokenProvider.getAccessTokenExpirationSeconds();
                tokenBlacklistService.blacklistToken(jti, ttlSeconds);
            } catch (Exception e) {
                // Token may be invalid/expired — still revoke refresh token below
                log.warn("[Logout] Could not blacklist access token: {}", e.getMessage());
            }
        }

        // Revoke the refresh token in the database (existing behavior, unchanged)
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String tokenHash = JwtTokenProvider.hashToken(rawRefreshToken);
            refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
                token.setRevokedAt(Instant.now());
                refreshTokenRepository.save(token);
                log.info("[Logout] Refresh token revoked for user: {}", token.getUser().getId());
            });
        }
    }

    /**
     * Backward-compatible overload — delegates to the new signature.
     * Existing callers that only pass a refresh token continue to work.
     */
    @Transactional
    public void logout(String rawRefreshToken) {
        logout(rawRefreshToken, null);
    }

    @Transactional(readOnly = true)
    public UserResponse getProfile(UUID userId) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        return mapToUserResponse(user);
    }

    @Transactional
    public UserResponse updateProfile(UUID userId, UpdateMeRequest request) {
        User user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + userId));

        if (request.fullName() != null) {
            user.setDisplayName(request.fullName().strip());
        }
        if (request.phone() != null) {
            String phone = request.phone().strip();
            user.setPhone(phone.isEmpty() ? null : phone);
        }
        if (request.address() != null) {
            String address = request.address().strip();
            user.setAddress(address.isEmpty() ? null : address);
        }

        return mapToUserResponse(user);
    }

    private TokenResponse issueAndStoreTokens(User user) {
        Set<String> roles = rbacService.getUserRoles(user);
        Set<String> permissions = rbacService.getUserPermissions(user);

        String accessToken = jwtTokenProvider.generateAccessToken(
            user.getId(),
            user.getEmail(),
            user.getDisplayName(),
            roles,
            permissions
        );

        String rawRefreshToken = jwtTokenProvider.generateRefreshToken(user.getId());
        String tokenHash = JwtTokenProvider.hashToken(rawRefreshToken);

        Instant expiresAt = Instant.now().plusMillis(jwtTokenProvider.getRefreshTokenExpirationMs());

        RefreshToken refreshTokenEntity = RefreshToken.builder()
            .user(user)
            .tokenHash(tokenHash)
            .expiresAt(expiresAt)
            .build();

        refreshTokenRepository.save(refreshTokenEntity);

        return TokenResponse.builder()
            .accessToken(accessToken)
            .refreshToken(rawRefreshToken)
            .tokenType("Bearer")
            .expiresInSeconds(jwtTokenProvider.getAccessTokenExpirationSeconds())
            .build();
    }

    public TokenResponse issueTokens(User user) {
        return issueAndStoreTokens(user);
    }

    public UserResponse mapToUserResponse(User user) {
        return UserResponse.builder()
            .id(user.getId())
            .email(user.getEmail())
            .displayName(user.getDisplayName())
            .avatarUrl(user.getAvatarUrl())
            .phone(user.getPhone())
            .address(user.getAddress())
            .status(user.getStatus())
            .emailVerified(user.isEmailVerified())
            .roles(rbacService.getUserRoles(user))
            .permissions(rbacService.getUserPermissions(user))
            .createdAt(user.getCreatedAt())
            .build();
    }
}
