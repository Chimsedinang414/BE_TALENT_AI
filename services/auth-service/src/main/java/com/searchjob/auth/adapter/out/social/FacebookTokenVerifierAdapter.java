package com.searchjob.auth.adapter.out.social;

import com.searchjob.auth.application.port.out.SocialTokenVerifierPort;
import com.searchjob.auth.domain.exception.SocialAuthException;
import com.searchjob.auth.domain.model.AuthProvider;
import com.searchjob.auth.domain.model.SocialUserProfile;
import com.searchjob.auth.domain.service.EmailNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/** Outbound OAuth2 adapter verifying Facebook access tokens against Graph API. */
@Component
public class FacebookTokenVerifierAdapter implements SocialTokenVerifierPort {

    private static final Logger log = LoggerFactory.getLogger(FacebookTokenVerifierAdapter.class);
    private static final String FACEBOOK_ME_URL =
            "https://graph.facebook.com/me?fields=id,name,email,picture.width(250).height(250)&access_token={token}";
    private static final String FACEBOOK_APP_URL =
            "https://graph.facebook.com/app?fields=id&access_token={token}";

    private final RestTemplate restTemplate;
    private final String expectedAppId;

    @Autowired
    public FacebookTokenVerifierAdapter(
            RestTemplate restTemplate,
            @Value("${oauth.facebook.app-id:${FACEBOOK_APP_ID:}}") String expectedAppId) {
        this.restTemplate = restTemplate;
        this.expectedAppId = (expectedAppId != null && !expectedAppId.isBlank())
                ? expectedAppId.trim()
                : null;
    }

    public FacebookTokenVerifierAdapter(RestTemplate restTemplate) {
        this(restTemplate, null);
    }

    @Override
    public AuthProvider getProvider() {
        return AuthProvider.FACEBOOK;
    }

    @Override
    public SocialUserProfile verify(String token) {
        if (token == null || token.isBlank()) {
            throw new SocialAuthException("Facebook access token cannot be empty");
        }
        if (expectedAppId == null) {
            throw new SocialAuthException("Facebook OAuth app ID is not configured");
        }

        try {
            log.debug("[FacebookOAuth] Verifying token app ownership with Facebook Graph API");
            ResponseEntity<Map<String, Object>> appResponse = restTemplate.exchange(
                    FACEBOOK_APP_URL,
                    HttpMethod.GET,
                    null,
                    new ParameterizedTypeReference<>() {},
                    token
            );

            Map<String, Object> appBody = appResponse.getBody();
            String actualAppId = appBody != null ? String.valueOf(appBody.get("id")) : null;
            if (actualAppId == null || !actualAppId.equals(expectedAppId)) {
                log.warn("[FacebookOAuth] Token app_id mismatch. Expected: {}, Actual: {}",
                        expectedAppId, actualAppId);
                throw new SocialAuthException(
                        "Facebook token was not issued for this application (app_id mismatch)");
            }

            log.debug("[FacebookOAuth] Verifying token user profile with Facebook Graph API");
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    FACEBOOK_ME_URL,
                    HttpMethod.GET,
                    null,
                    new ParameterizedTypeReference<>() {},
                    token
            );

            Map<String, Object> body = response.getBody();
            if (body == null || !body.containsKey("id")) {
                throw new SocialAuthException("Invalid token response from Facebook");
            }

            String providerUserId = (String) body.get("id");
            String name = String.valueOf(body.getOrDefault("name", "Facebook User"));
            String email = (String) body.get("email");

            if (email == null || email.isBlank()) {
                throw new SocialAuthException(
                        "Facebook account did not grant email permission. Please grant email access to log in.");
            }

            String pictureUrl = extractPictureUrl(body);
            return new SocialUserProfile(
                    AuthProvider.FACEBOOK,
                    providerUserId,
                    EmailNormalizer.canonicalize(email),
                    name,
                    pictureUrl,
                    true
            );
        } catch (HttpStatusCodeException ex) {
            log.warn("[FacebookOAuth] Verification failed with status {}: {}",
                    ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new SocialAuthException("Facebook token verification failed: " + ex.getStatusText());
        } catch (RestClientException ex) {
            log.error("[FacebookOAuth] Error communicating with Facebook Graph API", ex);
            throw new SocialAuthException("Could not connect to Facebook authentication service");
        }
    }

    private String extractPictureUrl(Map<String, Object> body) {
        if (body.get("picture") instanceof Map<?, ?> pictureMap
                && pictureMap.get("data") instanceof Map<?, ?> dataMap) {
            Object url = dataMap.get("url");
            return url instanceof String s ? s : null;
        }
        return null;
    }
}
