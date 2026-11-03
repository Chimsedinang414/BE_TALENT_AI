package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.exception.SocialAuthException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.time.Instant;

@Component
public class FacebookTokenVerifier implements SocialTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(FacebookTokenVerifier.class);
    private final RestTemplate restTemplate;
    private final String clientId;
    private final String clientSecret;
    private final String graphUrl;

    public FacebookTokenVerifier(RestTemplate restTemplate,
                                 @Value("${oauth.facebook.client-id:}") String clientId,
                                 @Value("${oauth.facebook.client-secret:}") String clientSecret,
                                 @Value("${oauth.facebook.api-version:}") String apiVersion) {
        this.restTemplate = restTemplate;
        this.clientId = clientId.trim();
        this.clientSecret = clientSecret.trim();
        String version = apiVersion.trim();
        if (!version.isEmpty() && !version.matches("v[0-9]+[.][0-9]+")) {
            throw new IllegalArgumentException("FACEBOOK_API_VERSION must have the form v<number>.<number>");
        }
        this.graphUrl = "https://graph.facebook.com/" + (version.isEmpty() ? "" : version + "/");
    }

    @Override
    public AuthProvider getProvider() {
        return AuthProvider.FACEBOOK;
    }

    @Override
    @SuppressWarnings("unchecked")
    public SocialUserProfile verify(String token) {
        if (token == null || token.isBlank()) {
            throw new SocialAuthException("Facebook access token cannot be empty");
        }
        if (clientId.isBlank() || clientSecret.isBlank()) {
            throw new SocialAuthException("Facebook login is not configured", HttpStatus.SERVICE_UNAVAILABLE);
        }

        try {
            String inspectedUserId = inspectToken(token);
            log.debug("[FacebookOAuth] Verifying token with Facebook Graph API");
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                graphUrl + "me?fields=id,name,email,picture.width(250).height(250)",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                new ParameterizedTypeReference<Map<String, Object>>() {}
            );

            Map<String, Object> body = response.getBody();
            if (body == null || !body.containsKey("id")) {
                throw new SocialAuthException("Invalid token response from Facebook");
            }

            String providerUserId = (String) body.get("id");
            if (!inspectedUserId.equals(providerUserId)) {
                throw new SocialAuthException("Facebook token user does not match profile");
            }
            String name = (String) body.getOrDefault("name", "Facebook User");
            String email = (String) body.get("email");

            if (email == null || email.isBlank()) {
                throw new SocialAuthException("Facebook account did not grant email permission. Please grant email access to log in.");
            }

            String pictureUrl = null;
            if (body.get("picture") instanceof Map<?, ?> pictureMap) {
                Object dataObj = pictureMap.get("data");
                if (dataObj instanceof Map<?, ?> dataMap) {
                    pictureUrl = (String) dataMap.get("url");
                }
            }

            return SocialUserProfile.builder()
                .provider(AuthProvider.FACEBOOK)
                .providerUserId(providerUserId)
                .email(email.toLowerCase().trim())
                .displayName(name)
                .avatarUrl(pictureUrl)
                .emailVerified(true)
                .build();

        } catch (HttpStatusCodeException ex) {
            log.warn("[FacebookOAuth] Verification failed with status {}", ex.getStatusCode());
            throw new SocialAuthException("Facebook token verification failed: " + ex.getStatusText());
        } catch (RestClientException ex) {
            log.error("[FacebookOAuth] Error communicating with Facebook Graph API");
            throw new SocialAuthException("Could not connect to Facebook authentication service");
        }
    }

    private String inspectToken(String token) {
        HttpHeaders headers = new HttpHeaders();
        // Keep the app secret in the Authorization header, out of the request URL.
        headers.setBearerAuth(clientId + "|" + clientSecret);
        ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                graphUrl + "debug_token?input_token={token}", HttpMethod.GET,
                new HttpEntity<>(headers), new ParameterizedTypeReference<Map<String, Object>>() {}, token);
        Map<String, Object> body = response.getBody();
        if (body == null || !(body.get("data") instanceof Map<?, ?> data)
                || !Boolean.TRUE.equals(data.get("is_valid"))) {
            throw new SocialAuthException("Facebook token is invalid or expired");
        }
        if (!clientId.equals(data.get("app_id"))) {
            throw new SocialAuthException("Facebook token was not issued for this application");
        }
        if (!"USER".equals(data.get("type")) || !(data.get("user_id") instanceof String userId)
                || userId.isBlank()) {
            throw new SocialAuthException("Facebook user access token is required");
        }
        for (String field : new String[]{"expires_at", "data_access_expires_at"}) {
            Object value = data.get(field);
            if (value instanceof Number expiry && expiry.longValue() > 0
                    && expiry.longValue() <= Instant.now().getEpochSecond()) {
                throw new SocialAuthException("Facebook token is expired");
            }
        }
        return userId;
    }
}
