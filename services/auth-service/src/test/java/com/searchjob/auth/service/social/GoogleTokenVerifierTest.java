package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.exception.SocialAuthException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class GoogleTokenVerifierTest {

    @Mock
    private RestTemplate restTemplate;

    private GoogleTokenVerifier googleTokenVerifier;

    @BeforeEach
    void setUp() {
        googleTokenVerifier = new GoogleTokenVerifier(restTemplate, "talentai.apps.googleusercontent.com");
    }

    @Test
    @DisplayName("should verify Google token successfully and return user profile")
    void should_verify_google_token_successfully() {
        Map<String, Object> googleResponse = Map.of(
            "sub", "google_12345",
            "aud", "talentai.apps.googleusercontent.com",
            "email", "candidate@gmail.com",
            "name", "Candidate Name",
            "picture", "https://avatar.url/pic.jpg",
            "email_verified", "true"
        );

        when(restTemplate.exchange(
            anyString(),
            eq(HttpMethod.GET),
            isNull(),
            any(ParameterizedTypeReference.class),
            eq("valid_token")
        )).thenReturn(ResponseEntity.ok(googleResponse));

        SocialUserProfile profile = googleTokenVerifier.verify("valid_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(profile.getProviderUserId()).isEqualTo("google_12345");
        assertThat(profile.getEmail()).isEqualTo("candidate@gmail.com");
        assertThat(profile.getDisplayName()).isEqualTo("Candidate Name");
        assertThat(profile.getAvatarUrl()).isEqualTo("https://avatar.url/pic.jpg");
        assertThat(profile.isEmailVerified()).isTrue();
    }

    @Test
    void rejectsTokenIssuedForAnotherApplication() {
        stubResponse(Map.of("sub", "google_12345", "aud", "another-app", "email", "user@gmail.com"));
        assertThatThrownBy(() -> googleTokenVerifier.verify("token"))
                .isInstanceOf(SocialAuthException.class).hasMessageContaining("not issued for this application");
    }

    @Test
    void rejectsMissingAudience() {
        stubResponse(Map.of("sub", "google_12345", "email", "user@gmail.com"));
        assertThatThrownBy(() -> googleTokenVerifier.verify("token"))
                .isInstanceOf(SocialAuthException.class).hasMessageContaining("not issued for this application");
    }

    @Test
    void missingClientIdDisablesGoogleLoginWithoutCallingProvider() {
        GoogleTokenVerifier unconfigured = new GoogleTokenVerifier(restTemplate, " ");
        assertThatThrownBy(() -> unconfigured.verify("token"))
                .isInstanceOf(SocialAuthException.class).hasMessageContaining("not configured");
        verifyNoInteractions(restTemplate);
    }

    @SuppressWarnings("unchecked")
    private void stubResponse(Map<String, Object> response) {
        when(restTemplate.exchange(anyString(), eq(HttpMethod.GET), isNull(),
                any(ParameterizedTypeReference.class), eq("token")))
                .thenReturn(ResponseEntity.ok(response));
    }

    @Test
    @DisplayName("should throw SocialAuthException when token is empty")
    void should_throw_when_token_is_empty() {
        assertThatThrownBy(() -> googleTokenVerifier.verify(""))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("empty");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Google API returns 400 Bad Request")
    void should_throw_when_google_returns_400() {
        when(restTemplate.exchange(
            anyString(),
            eq(HttpMethod.GET),
            isNull(),
            any(ParameterizedTypeReference.class),
            eq("invalid_token")
        )).thenThrow(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad Request"));

        assertThatThrownBy(() -> googleTokenVerifier.verify("invalid_token"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("Google token verification failed");
    }
}
