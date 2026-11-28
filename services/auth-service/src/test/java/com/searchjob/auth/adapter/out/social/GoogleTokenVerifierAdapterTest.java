package com.searchjob.auth.adapter.out.social;

import com.searchjob.auth.domain.exception.SocialAuthException;
import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.SocialUserProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleTokenVerifierAdapterTest {

    @Test
    @DisplayName("Should return normalized SocialUserProfile when Google tokeninfo returns valid claims")
    void should_verifyGoogleToken_when_validResponse() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(restTemplate, "expected-client-id");

        server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?id_token=good-token"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "sub": "g-12345",
                          "email": "Alice@Gmail.COM ",
                          "name": "Alice Google",
                          "picture": "https://lh3.googleusercontent.com/a/avatar.jpg",
                          "email_verified": "true",
                          "aud": "expected-client-id"
                        }
                        """, MediaType.APPLICATION_JSON));

        SocialUserProfile profile = adapter.verify("good-token");

        assertThat(profile.provider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(profile.providerUserId()).isEqualTo("g-12345");
        assertThat(profile.email()).isEqualTo("alice@gmail.com");
        assertThat(profile.displayName()).isEqualTo("Alice Google");
        assertThat(profile.avatarUrl()).isEqualTo("https://lh3.googleusercontent.com/a/avatar.jpg");
        assertThat(profile.emailVerified()).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("Should reject blank Google ID token without calling HTTP endpoint")
    void should_throwSocialAuthException_when_tokenBlank() {
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(new RestTemplate());

        assertThatThrownBy(() -> adapter.verify("   "))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("cannot be empty");
    }

    @Test
    @DisplayName("Should reject Google login when the expected client ID is not configured")
    void should_throwSocialAuthException_whenClientIdMissing() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(restTemplate);

        assertThatThrownBy(() -> adapter.verify("valid-looking-token"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("client ID is not configured");
        server.verify();
    }

    @Test
    @DisplayName("Should reject Google token when audience does not match configured client ID")
    void should_throwSocialAuthException_when_audienceMismatches() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(restTemplate, "our-client-id");

        server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?id_token=other-aud-token"))
                .andRespond(withSuccess("""
                        {
                          "sub": "g-999",
                          "email": "alice@gmail.com",
                          "aud": "foreign-client-id"
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.verify("other-aud-token"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("audience mismatch");
        server.verify();
    }

    @Test
    @DisplayName("Should reject Google response missing email or sub")
    void should_throwSocialAuthException_when_claimsMissing() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(restTemplate, "expected-client-id");

        server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?id_token=no-email"))
                .andRespond(withSuccess("""
                        {
                          "sub": "g-999",
                          "aud": "expected-client-id",
                          "name": "No Email"
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.verify("no-email"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("email");
        server.verify();
    }

    @Test
    @DisplayName("Should wrap HTTP 400 and network failures into SocialAuthException")
    void should_wrapHttpAndRestClientErrors() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        GoogleTokenVerifierAdapter adapter = new GoogleTokenVerifierAdapter(restTemplate, "expected-client-id");

        server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?id_token=invalid-jwt"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"error_description\":\"Invalid Value\"}"));

        assertThatThrownBy(() -> adapter.verify("invalid-jwt"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("verification failed");

        server.reset();
        server.expect(requestTo("https://oauth2.googleapis.com/tokeninfo?id_token=net-fail"))
                .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> adapter.verify("net-fail"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("Could not connect to Google");
    }
}
