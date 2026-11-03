package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.exception.SocialAuthException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FacebookTokenVerifierTest {
    private static final String BASE = "https://graph.facebook.com/v23.0/";
    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private FacebookTokenVerifier verifier;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        verifier = new FacebookTokenVerifier(restTemplate, "app-123", "test-secret", "v23.0");
    }

    @Test
    void acceptsValidUserTokenForConfiguredApp() {
        expectDebug(validDebug());
        expectProfile("""
                {"id":"fb-123","email":"user@example.com","name":"Facebook User",
                 "picture":{"data":{"url":"https://example.com/avatar.jpg"}}}
                """);
        SocialUserProfile profile = verifier.verify("user-token");
        assertThat(profile.getProvider()).isEqualTo(AuthProvider.FACEBOOK);
        assertThat(profile.getProviderUserId()).isEqualTo("fb-123");
        assertThat(profile.getEmail()).isEqualTo("user@example.com");
        assertThat(profile.getAvatarUrl()).isEqualTo("https://example.com/avatar.jpg");
        server.verify();
    }

    @Test
    void rejectsOtherAppBeforeRequestingProfile() {
        expectDebug(validDebug().replace("app-123", "other-app"));
        assertRejected("not issued for this application");
    }

    @Test
    void rejectsInvalidTokenBeforeRequestingProfile() {
        expectDebug("{\"data\":{\"is_valid\":false}}");
        assertRejected("invalid or expired");
    }

    @Test
    void rejectsMissingDebugData() {
        expectDebug("{}");
        assertRejected("invalid or expired");
    }

    @Test
    void rejectsMissingAppId() {
        expectDebug(validDebug().replace("\"app_id\":\"app-123\",", ""));
        assertRejected("not issued for this application");
    }

    @Test
    void rejectsPageToken() {
        expectDebug(validDebug().replace("USER", "PAGE"));
        assertRejected("user access token is required");
    }

    @Test
    void rejectsExpiredTokenEvenWhenProviderSaysValid() {
        expectDebug(validDebug().replace("4102444800", "1"));
        assertRejected("expired");
    }

    @Test
    void rejectsExpiredDataAccess() {
        expectDebug(validDebug().replace("\"data_access_expires_at\":0", "\"data_access_expires_at\":1"));
        assertRejected("expired");
    }

    @Test
    void rejectsProfileIdentityDifferentFromInspectedUser() {
        expectDebug(validDebug());
        expectProfile("{\"id\":\"someone-else\",\"email\":\"user@example.com\"}");
        assertRejected("does not match profile");
    }

    @Test
    void rejectsMissingEmail() {
        expectDebug(validDebug());
        expectProfile("{\"id\":\"fb-123\",\"name\":\"No Email\"}");
        assertRejected("did not grant email permission");
    }

    @Test
    void rejectsProviderHttpError() {
        server.expect(requestTo(BASE + "debug_token?input_token=user-token"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertRejected("Facebook token verification failed");
    }

    @Test
    void rejectsBlankTokenWithoutCallingProvider() {
        assertThatThrownBy(() -> verifier.verify(" ")).isInstanceOf(SocialAuthException.class)
                .hasMessageContaining("empty");
        server.verify();
    }

    @Test
    void missingConfigurationDisablesFacebookWithoutCallingProvider() {
        for (String[] credentials : new String[][]{{"", "secret"}, {"app", " "}}) {
            FacebookTokenVerifier unconfigured = new FacebookTokenVerifier(restTemplate,
                    credentials[0], credentials[1], "");
            assertThatThrownBy(() -> unconfigured.verify("user-token"))
                    .isInstanceOf(SocialAuthException.class).hasMessageContaining("not configured");
        }
        server.verify();
    }

    @Test
    void rejectsInvalidApiVersion() {
        assertThatThrownBy(() -> new FacebookTokenVerifier(restTemplate, "app", "secret", "bad/version"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("FACEBOOK_API_VERSION");
    }

    private String validDebug() {
        return """
                {"data":{"is_valid":true,"app_id":"app-123","type":"USER",
                 "user_id":"fb-123","expires_at":4102444800,"data_access_expires_at":0}}
                """;
    }

    private void expectDebug(String response) {
        server.expect(requestTo(BASE + "debug_token?input_token=user-token"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer app-123|test-secret"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
    }

    private void expectProfile(String response) {
        server.expect(requestTo(BASE + "me?fields=id,name,email,picture.width(250).height(250)"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer user-token"))
                .andRespond(withSuccess(response, MediaType.APPLICATION_JSON));
    }

    private void assertRejected(String message) {
        assertThatThrownBy(() -> verifier.verify("user-token"))
                .isInstanceOf(SocialAuthException.class).hasMessageContaining(message);
        server.verify();
    }
}
