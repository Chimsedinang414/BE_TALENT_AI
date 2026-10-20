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

@ExtendWith(MockitoExtension.class)
class FacebookTokenVerifierTest {

    @Mock
    private RestTemplate restTemplate;

    private FacebookTokenVerifier facebookTokenVerifier;

    @BeforeEach
    void setUp() {
        facebookTokenVerifier = new FacebookTokenVerifier(restTemplate);
    }

    @Test
    @DisplayName("should verify Facebook token successfully and return user profile")
    void should_verify_facebook_token_successfully() {
        Map<String, Object> pictureData = Map.of("data", Map.of("url", "https://fb.com/avatar.jpg"));
        Map<String, Object> fbResponse = Map.of(
            "id", "fb_98765",
            "name", "Facebook User",
            "email", "fb.user@facebook.com",
            "picture", pictureData
        );

        when(restTemplate.exchange(
            anyString(),
            eq(HttpMethod.GET),
            isNull(),
            any(ParameterizedTypeReference.class),
            eq("valid_fb_token")
        )).thenReturn(ResponseEntity.ok(fbResponse));

        SocialUserProfile profile = facebookTokenVerifier.verify("valid_fb_token");

        assertThat(profile).isNotNull();
        assertThat(profile.getProvider()).isEqualTo(AuthProvider.FACEBOOK);
        assertThat(profile.getProviderUserId()).isEqualTo("fb_98765");
        assertThat(profile.getEmail()).isEqualTo("fb.user@facebook.com");
        assertThat(profile.getDisplayName()).isEqualTo("Facebook User");
        assertThat(profile.getAvatarUrl()).isEqualTo("https://fb.com/avatar.jpg");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Facebook token is blank")
    void should_throw_when_token_is_blank() {
        assertThatThrownBy(() -> facebookTokenVerifier.verify("  "))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("empty");
    }

    @Test
    @DisplayName("should throw SocialAuthException when email is not provided by Facebook")
    void should_throw_when_email_missing() {
        Map<String, Object> fbResponse = Map.of(
            "id", "fb_no_email",
            "name", "No Email User"
        );

        when(restTemplate.exchange(
            anyString(),
            eq(HttpMethod.GET),
            isNull(),
            any(ParameterizedTypeReference.class),
            eq("token_without_email")
        )).thenReturn(ResponseEntity.ok(fbResponse));

        assertThatThrownBy(() -> facebookTokenVerifier.verify("token_without_email"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("did not grant email permission");
    }

    @Test
    @DisplayName("should throw SocialAuthException when Facebook Graph API returns 401 Unauthorized")
    void should_throw_when_facebook_api_errors() {
        when(restTemplate.exchange(
            anyString(),
            eq(HttpMethod.GET),
            isNull(),
            any(ParameterizedTypeReference.class),
            eq("expired_token")
        )).thenThrow(new HttpClientErrorException(HttpStatus.UNAUTHORIZED, "Unauthorized"));

        assertThatThrownBy(() -> facebookTokenVerifier.verify("expired_token"))
            .isInstanceOf(SocialAuthException.class)
            .hasMessageContaining("Facebook token verification failed");
    }
}
