package com.searchjob.notification.adapter.in.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.dto.EmailBounceEvent;
import com.searchjob.notification.service.EmailBounceService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications/email/bounces")
public class EmailBounceController {
    private final String secret;
    private final ObjectMapper mapper;
    private final EmailBounceService bounceService;

    public EmailBounceController(
            @Value("${notification.email.bounce-webhook-secret:}") String secret,
            ObjectMapper mapper,
            EmailBounceService bounceService) {
        this.secret = secret;
        this.mapper = mapper;
        this.bounceService = bounceService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> receive(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Notification-Bounce-Signature", required = false) String signature) {
        if (secret == null || secret.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Bounce webhook is not configured");
        if (!verify(rawBody, signature)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                "Invalid bounce webhook signature");
        try {
            EmailBounceEvent event = mapper.readValue(rawBody, EmailBounceEvent.class);
            if (event.email() == null || !event.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
                    || event.providerEventId() == null || event.providerEventId().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "email and providerEventId are required");
            }
            bounceService.recordBounce(event.email(), event.providerEventId(), event.reason());
            return ResponseEntity.ok(Map.of("success", true, "data", Map.of("recorded", true)));
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid bounce event payload");
        }
    }

    private boolean verify(String raw, String signature) {
        if (signature == null || !signature.matches("(?i)sha256=[0-9a-f]{64}")) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = "sha256=" + HexFormat.of().formatHex(mac.doFinal(raw.getBytes(StandardCharsets.UTF_8)));
            return MessageDigest.isEqual(expected.toLowerCase().getBytes(StandardCharsets.US_ASCII),
                    signature.toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (Exception ex) {
            return false;
        }
    }
}
