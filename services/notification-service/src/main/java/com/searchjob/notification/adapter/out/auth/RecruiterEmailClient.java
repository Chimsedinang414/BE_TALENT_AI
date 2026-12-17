package com.searchjob.notification.adapter.out.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

@Component
public class RecruiterEmailClient {
    private static final Logger log = LoggerFactory.getLogger(RecruiterEmailClient.class);
    private final String baseUrl;
    private final String token;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(500)).build();

    public RecruiterEmailClient(@Value("${NOTIFICATION_AUTH_URL:http://auth-service:3001}") String baseUrl,
                                @Value("${NOTIFICATION_LOOKUP_TOKEN:}") String token, ObjectMapper mapper) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.token = token;
        this.mapper = mapper;
    }

    // Email is optional. Never let an unavailable directory prevent in-app delivery.
    public String lookup(String userId) {
        if (token.isBlank() || token.length() < 32) return "";
        try {
            UUID id = UUID.fromString(userId);
            var request = HttpRequest.newBuilder(URI.create(baseUrl + "/internal/notifications/recruiters/" + id + "/email"))
                    .timeout(Duration.ofSeconds(1)).header("X-Service-Token", token).GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Recruiter email unavailable, status={}", response.statusCode());
                return "";
            }
            var recipient = mapper.readTree(response.body());
            if (id.toString().equals(recipient.path("userId").asText())) return recipient.path("email").asText("");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.warn("Recruiter email lookup failed: {}", ex.getClass().getSimpleName());
        }
        return "";
    }
}
