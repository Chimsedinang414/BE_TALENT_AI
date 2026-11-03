package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.exception.SocialAuthException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleTokenVerifierTest {

    private FakeRestTemplate fakeRestTemplate;

    @BeforeEach
    void setUp() {
        fakeRestTemplate = new FakeRestTemplate();
    }

    @Test
    @DisplayName("should verify Google token successfully when aud matches configured client ID")
    void should_verify_google_token_successfully_when_aud_matches() {
        String expectedClientId = "talentai-client-123.apps.googleusercontent.com";
        GoogleTokenVerifier verifier = new GoogleTokenVerifier(fakeRestTemplate, expectedClientId);

        Map<String, Object> googleResponse = Map.of(
            "sub", "google_12345",
            "aud", expectedClientId,
            "email", "candidate@gmail.com",
            "name", "Candidate Name",
            "picture", "https://avatar.url/pic.jpg",
            "email_verified", "true"
        );
        fakeRestTemplate.setResponse("tokeninfo", googleResponse);

        SocialUserProfile profile = verifier.verify("valid_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(profile.getProviderUserId()).isEqualTo("google_12345");
        assertThat(profile.getEmail()).isEqualTo("candidate@gmail.com");
        assertThat(profile.getDisplayName()).isEqualTo("Candidate Name");
        assertThat(profile.getAvatarUrl()).isEqualTo("https://avatar.url/pic.jpg");
        assertThat(profile.isEmailVerified()).isTrue();
    }

    @Test
    @DisplayName("should throw SocialAuthException when aud does not match configured client ID")
    void should_throw_when_aud_mismatches() {
        String expectedClientId = "talentai-client-123.apps.googleusercontent.com";
        GoogleTokenVerifier verifier = new GoogleTokenVerifier(fakeRestTemplate, expectedClientId);

        Map<String, Object> googleResponse = Map.of(
            "sub", "google_12345",
            "aud", "other-malicious-client-id.apps.googleusercontent.com",
            "email", "candidate@gmail.com",
            "name", "Candidate Name",
            "email_verified", "true"
        );
        fakeRestTemplate.setResponse("tokeninfo", googleResponse);

        assertThatThrownBy(() -> verifier.verify("token_from_another_app"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("audience mismatch");
    }

    @Test
    @DisplayName("should verify Google token successfully when client ID is not configured (optional in dev)")
    void should_verify_google_token_when_client_id_not_configured() {
        GoogleTokenVerifier verifier = new GoogleTokenVerifier(fakeRestTemplate, null);

        Map<String, Object> googleResponse = Map.of(
            "sub", "google_99999",
            "email", "developer@gmail.com",
            "name", "Dev User",
            "email_verified", "true"
        );
        fakeRestTemplate.setResponse("tokeninfo", googleResponse);

        SocialUserProfile profile = verifier.verify("dev_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getEmail()).isEqualTo("developer@gmail.com");
    }

    @Test
    @DisplayName("should throw SocialAuthException when token is empty")
    void should_throw_when_token_is_empty() {
        GoogleTokenVerifier verifier = new GoogleTokenVerifier(fakeRestTemplate);

        assertThatThrownBy(() -> verifier.verify(""))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("empty");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Google API returns 400 Bad Request")
    void should_throw_when_google_returns_400() {
        GoogleTokenVerifier verifier = new GoogleTokenVerifier(fakeRestTemplate);
        fakeRestTemplate.setException(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad Request"));

        assertThatThrownBy(() -> verifier.verify("invalid_token"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("Google token verification failed");
    }

    private static class FakeRestTemplate extends RestTemplate {
        private final Map<String, Object> responses = new HashMap<>();
        private RuntimeException exceptionToThrow;

        void setResponse(String urlSubstring, Object body) {
            responses.put(urlSubstring, body);
        }

        void setException(RuntimeException ex) {
            this.exceptionToThrow = ex;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> ResponseEntity<T> exchange(
                String url,
                HttpMethod method,
                HttpEntity<?> requestEntity,
                ParameterizedTypeReference<T> responseType,
                Object... uriVariables
        ) {
            if (exceptionToThrow != null) {
                throw exceptionToThrow;
            }
            for (Map.Entry<String, Object> entry : responses.entrySet()) {
                if (url.contains(entry.getKey())) {
                    return (ResponseEntity<T>) ResponseEntity.ok(entry.getValue());
                }
            }
            return ResponseEntity.notFound().build();
        }
    }
}
