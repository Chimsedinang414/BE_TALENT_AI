package com.searchjob.auth.service.social;

import com.searchjob.auth.dto.response.SocialUserProfile;
import com.searchjob.auth.entity.AuthProvider;
import com.searchjob.auth.exception.SocialAuthException;
import org.springframework.beans.factory.annotation.Autowired;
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

@Component
public class GoogleTokenVerifier implements SocialTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleTokenVerifier.class);
    private static final String GOOGLE_TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo?id_token={token}";

    private final RestTemplate restTemplate;
    private final String expectedClientId;

    @Autowired
    public GoogleTokenVerifier(
            RestTemplate restTemplate,
            @Value("${oauth.google.client-id:${GOOGLE_CLIENT_ID:}}") String expectedClientId
    ) {
        this.restTemplate = restTemplate;
        this.expectedClientId = (expectedClientId != null && !expectedClientId.isBlank())
                ? expectedClientId.trim()
                : null;
    }

    public GoogleTokenVerifier(RestTemplate restTemplate) {
        this(restTemplate, null);
    }

    @Override
    public AuthProvider getProvider() {
        return AuthProvider.GOOGLE;
    }

    @Override
    public SocialUserProfile verify(String token) {
        if (token == null || token.isBlank()) {
            throw new SocialAuthException("Google ID token cannot be empty");
        }

        try {
            log.debug("[GoogleOAuth] Verifying token with Google tokeninfo endpoint");
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                GOOGLE_TOKENINFO_URL,
                HttpMethod.GET,
                null,
                new ParameterizedTypeReference<Map<String, Object>>() {},
                token
            );

            Map<String, Object> body = response.getBody();
            if (body == null || !body.containsKey("sub")) {
                throw new SocialAuthException("Invalid token response from Google");
            }

            // Verify audience ('aud') if GOOGLE_CLIENT_ID is configured
            if (expectedClientId != null) {
                String aud = (String) body.get("aud");
                if (aud == null || !aud.equals(expectedClientId)) {
                    log.warn("[GoogleOAuth] Token audience mismatch. Expected: {}, Actual: {}", expectedClientId, aud);
                    throw new SocialAuthException("Google token was not issued for this application (audience mismatch)");
                }
            }

            String providerUserId = (String) body.get("sub");
            String email = (String) body.get("email");
            String name = (String) body.getOrDefault("name", "Google User");
            String picture = (String) body.get("picture");
            Object emailVerifiedObj = body.get("email_verified");
            boolean emailVerified = emailVerifiedObj != null && Boolean.parseBoolean(emailVerifiedObj.toString());

            if (email == null || email.isBlank()) {
                throw new SocialAuthException("Google account does not provide an email address");
            }

            return SocialUserProfile.builder()
                .provider(AuthProvider.GOOGLE)
                .providerUserId(providerUserId)
                .email(email.toLowerCase().trim())
                .displayName(name)
                .avatarUrl(picture)
                .emailVerified(emailVerified)
                .build();

        } catch (HttpStatusCodeException ex) {
            log.warn("[GoogleOAuth] Verification failed with status {}: {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new SocialAuthException("Google token verification failed: " + ex.getStatusText());
        } catch (RestClientException ex) {
            log.error("[GoogleOAuth] Error communicating with Google tokeninfo endpoint", ex);
            throw new SocialAuthException("Could not connect to Google authentication service");
        }
    }
}
