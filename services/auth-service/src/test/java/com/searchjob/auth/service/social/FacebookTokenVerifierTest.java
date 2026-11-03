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

class FacebookTokenVerifierTest {

    private FakeRestTemplate fakeRestTemplate;

    @BeforeEach
    void setUp() {
        fakeRestTemplate = new FakeRestTemplate();
    }

    @Test
    @DisplayName("should verify Facebook token successfully when app_id matches configured App ID")
    void should_verify_facebook_token_successfully_when_app_id_matches() {
        String expectedAppId = "123456789012345";
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate, expectedAppId);

        // Mock response for /app endpoint
        fakeRestTemplate.setResponse("graph.facebook.com/app", Map.of("id", expectedAppId));

        // Mock response for /me endpoint
        Map<String, Object> pictureData = Map.of("data", Map.of("url", "https://fb.com/avatar.jpg"));
        Map<String, Object> meResponse = Map.of(
            "id", "fb_98765",
            "name", "Facebook User",
            "email", "fb.user@facebook.com",
            "picture", pictureData
        );
        fakeRestTemplate.setResponse("graph.facebook.com/me", meResponse);

        SocialUserProfile profile = verifier.verify("valid_fb_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getProvider()).isEqualTo(AuthProvider.FACEBOOK);
        assertThat(profile.getProviderUserId()).isEqualTo("fb_98765");
        assertThat(profile.getEmail()).isEqualTo("fb.user@facebook.com");
        assertThat(profile.getDisplayName()).isEqualTo("Facebook User");
        assertThat(profile.getAvatarUrl()).isEqualTo("https://fb.com/avatar.jpg");
    }

    @Test
    @DisplayName("should throw SocialAuthException when app_id does not match configured App ID")
    void should_throw_when_app_id_mismatches() {
        String expectedAppId = "123456789012345";
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate, expectedAppId);

        // Token belongs to another malicious/different app
        fakeRestTemplate.setResponse("graph.facebook.com/app", Map.of("id", "999999999999999"));

        assertThatThrownBy(() -> verifier.verify("token_from_another_app"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("app_id mismatch");
    }

    @Test
    @DisplayName("should verify Facebook token successfully when App ID is not configured (optional in dev)")
    void should_verify_facebook_token_when_app_id_not_configured() {
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate, null);

        Map<String, Object> meResponse = Map.of(
            "id", "fb_dev_user",
            "name", "Dev User",
            "email", "dev@facebook.com"
        );
        fakeRestTemplate.setResponse("graph.facebook.com/me", meResponse);

        SocialUserProfile profile = verifier.verify("dev_fb_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getEmail()).isEqualTo("dev@facebook.com");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Facebook token is blank")
    void should_throw_when_token_is_blank() {
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate);

        assertThatThrownBy(() -> verifier.verify("  "))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("empty");
    }

    @Test
    @DisplayName("should throw SocialAuthException when email is not provided by Facebook")
    void should_throw_when_email_missing() {
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate);

        Map<String, Object> meResponse = Map.of(
            "id", "fb_no_email",
            "name", "No Email User"
        );
        fakeRestTemplate.setResponse("graph.facebook.com/me", meResponse);

        assertThatThrownBy(() -> verifier.verify("token_without_email"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("did not grant email permission");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Facebook Graph API returns 400 Bad Request")
    void should_throw_when_facebook_returns_400() {
        FacebookTokenVerifier verifier = new FacebookTokenVerifier(fakeRestTemplate);
        fakeRestTemplate.setException(new HttpClientErrorException(HttpStatus.BAD_REQUEST, "Bad Request"));

        assertThatThrownBy(() -> verifier.verify("invalid_fb_token"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("Facebook token verification failed");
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
