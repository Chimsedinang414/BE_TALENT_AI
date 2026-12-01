package com.searchjob.notification.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

@Component
public class EmailUnsubscribeTokenService {
    private final String secret;
    private final String baseUrl;

    public EmailUnsubscribeTokenService(
            @Value("${notification.email.unsubscribe-secret}") String secret,
            @Value("${notification.email.unsubscribe-base-url:https://api.talentai.me}") String baseUrl) {
        if (secret == null || secret.isBlank()) throw new IllegalStateException("Notification unsubscribe secret is required");
        this.secret = secret;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public String createUrl(String recipientId) {
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(recipientId.getBytes(StandardCharsets.UTF_8));
        return baseUrl + "/api/v1/notifications/unsubscribe?token=" + payload + "." + sign(payload);
    }

    public String verify(String token) {
        if (token == null) return null;
        String[] parts = token.split("\\.", 2);
        if (parts.length != 2 || !MessageDigest.isEqual(
                sign(parts[0]).getBytes(StandardCharsets.US_ASCII), parts[1].getBytes(StandardCharsets.US_ASCII))) {
            return null;
        }
        try {
            String recipientId = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
            return recipientId.isBlank() ? null : recipientId;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII)));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not sign email unsubscribe token", ex);
        }
    }
}
