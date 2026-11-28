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

class FacebookTokenVerifierAdapterTest {

    @Test
    @DisplayName("Should verify app ownership and extract profile with nested picture URL")
    void should_verifyFacebookToken_when_validResponseAndMatchingAppId() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(restTemplate, "fb-app-123");

        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=good-fb-token"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"id\":\"fb-app-123\"}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token=good-fb-token"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "id": "fb-user-777",
                          "name": "Bob Facebook",
                          "email": "Bob@Example.COM ",
                          "picture": {
                            "data": {
                              "url": "https://graph.facebook.com/777/picture"
                            }
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        SocialUserProfile profile = adapter.verify("good-fb-token");

        assertThat(profile.provider()).isEqualTo(AuthProvider.FACEBOOK);
        assertThat(profile.providerUserId()).isEqualTo("fb-user-777");
        assertThat(profile.email()).isEqualTo("bob@example.com");
        assertThat(profile.displayName()).isEqualTo("Bob Facebook");
        assertThat(profile.avatarUrl()).isEqualTo("https://graph.facebook.com/777/picture");
        assertThat(profile.emailVerified()).isTrue();
        server.verify();
    }

    @Test
    @DisplayName("Should reject blank Facebook token before calling Graph API")
    void should_throwSocialAuthException_when_tokenBlank() {
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(new RestTemplate());

        assertThatThrownBy(() -> adapter.verify(""))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("cannot be empty");
    }

    @Test
    @DisplayName("Should reject Facebook login when the expected app ID is not configured")
    void should_throwSocialAuthException_whenAppIdMissing() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(restTemplate);

        assertThatThrownBy(() -> adapter.verify("valid-looking-token"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("app ID is not configured");
        server.verify();
    }

    @Test
    @DisplayName("Should reject token when Facebook app_id mismatches configured app ID")
    void should_throwSocialAuthException_when_appIdMismatches() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(restTemplate, "our-app-id");

        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=other-app-token"))
                .andRespond(withSuccess("{\"id\":\"attacker-app\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.verify("other-app-token"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("app_id mismatch");
        server.verify();
    }

    @Test
    @DisplayName("Should reject Facebook profile when email permission was not granted")
    void should_throwSocialAuthException_when_emailMissing() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(restTemplate, "expected-app-id");

        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=no-email"))
                .andRespond(withSuccess("{\"id\":\"expected-app-id\"}", MediaType.APPLICATION_JSON));

        server.expect(requestTo("https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token=no-email"))
                .andRespond(withSuccess("{\"id\":\"fb-1\",\"name\":\"No Email\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> adapter.verify("no-email"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("email");
        server.verify();
    }

    @Test
    @DisplayName("Should reject malformed payload lacking id and wrap HTTP or network errors")
    void should_wrapHttpNetworkAndMalformedErrors() {
        RestTemplate restTemplate = new RestTemplate();
        MockRestServiceServer server = MockRestServiceServer.bindTo(restTemplate).build();
        FacebookTokenVerifierAdapter adapter = new FacebookTokenVerifierAdapter(restTemplate, "expected-app-id");

        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=no-id"))
                .andRespond(withSuccess("{\"id\":\"expected-app-id\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token=no-id"))
                .andRespond(withSuccess("{\"email\":\"x@y.com\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> adapter.verify("no-id"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("Invalid token response");

        server.reset();
        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=unauthorized"))
                .andRespond(withSuccess("{\"id\":\"expected-app-id\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token=unauthorized"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":{\"message\":\"Bad token\"}}"));
        assertThatThrownBy(() -> adapter.verify("unauthorized"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("verification failed");

        server.reset();
        server.expect(requestTo("https://graph.facebook.com/app?fields=id&access_token=net-fail"))
                .andRespond(withSuccess("{\"id\":\"expected-app-id\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token=net-fail"))
                .andRespond(withException(new IOException("Timeout")));
        assertThatThrownBy(() -> adapter.verify("net-fail"))
                .isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("Could not connect to Facebook");
    }
}
