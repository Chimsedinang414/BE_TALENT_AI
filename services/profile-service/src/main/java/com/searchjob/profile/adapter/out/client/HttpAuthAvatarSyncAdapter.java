package com.searchjob.profile.adapter.out.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.searchjob.profile.application.port.out.AuthAvatarSyncPort;
import com.searchjob.profile.domain.model.Profile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * HTTP client adapter synchronizing candidate avatar URLs with auth-service ({@code /api/v1/me}).
 * Sync failures are logged and swallowed so profile reads/uploads remain resilient.
 */
@Component
public class HttpAuthAvatarSyncAdapter implements AuthAvatarSyncPort {

    private static final Logger log = LoggerFactory.getLogger(HttpAuthAvatarSyncAdapter.class);

    private final RestClient authClient;

    public HttpAuthAvatarSyncAdapter(@Value("${auth.service-url:http://localhost:3001}") String authServiceUrl) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(2));
        this.authClient = RestClient.builder()
                .baseUrl(authServiceUrl)
                .requestFactory(factory)
                .build();
    }

    @Override
    public Optional<String> fetchAvatarUrl(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return Optional.empty();
        }
        try {
            MeEnvelope response = authClient.get()
                    .uri("/api/v1/me")
                    .header("Authorization", bearerToken)
                    .retrieve()
                    .body(MeEnvelope.class);
            if (response == null || response.data() == null || response.data().profile() == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(Profile.normalizeBlankToNull(response.data().profile().avatarUrl()));
        } catch (RestClientException ex) {
            log.warn("[AuthAvatarSync] Failed to fetch avatarUrl from auth-service: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void syncAvatarUrl(String bearerToken, String avatarUrl) {
        if (bearerToken == null || bearerToken.isBlank()) {
            return;
        }
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("avatarUrl", Profile.normalizeBlankToNull(avatarUrl));
            authClient.put()
                    .uri("/api/v1/me/avatar")
                    .header("Authorization", bearerToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("[AuthAvatarSync] Failed to sync avatarUrl to auth-service: {}", ex.getMessage());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MeEnvelope(MeData data) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MeData(MeProfile profile) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MeProfile(String avatarUrl) {}
}
