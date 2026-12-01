package com.searchjob.notification.adapter.in.web;

import com.searchjob.notification.dto.RegisterDeviceRequest;
import com.searchjob.notification.entity.NotificationDevice;
import com.searchjob.notification.security.NotificationPrincipal;
import com.searchjob.notification.repository.NotificationDeviceRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/notifications/devices")
public class NotificationDeviceController {
    private final NotificationDeviceRepository devices;

    public NotificationDeviceController(NotificationDeviceRepository devices) {
        this.devices = devices;
    }

    @PostMapping
    public Map<String, Object> register(
            @AuthenticationPrincipal NotificationPrincipal principal,
            @Valid @RequestBody RegisterDeviceRequest request) {
        if (!"android".equalsIgnoreCase(request.platform())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only Android FCM devices are supported");
        }
        String token = request.token().trim();
        String id = sha256(token);
        NotificationDevice existing = devices.findById(id).orElse(null);
        if (existing != null && !principal.userId().equals(existing.recipientId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Device token is already registered to another user");
        }
        NotificationDevice device = devices.findByIdAndRecipientId(id, principal.userId()).orElseGet(NotificationDevice::new);
        device.id = id;
        device.recipientId = principal.userId();
        device.token = token;
        device.platform = "android";
        device.createdAt = device.createdAt == null ? Instant.now() : device.createdAt;
        device.updatedAt = Instant.now();
        NotificationDevice saved = devices.save(device);
        return Map.of("success", true, "data", Map.of("id", saved.id, "platform", saved.platform));
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> unregister(
            @AuthenticationPrincipal NotificationPrincipal principal,
            @PathVariable String id) {
        NotificationDevice device = devices.findByIdAndRecipientId(id, principal.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Device not found"));
        devices.delete(device);
        return Map.of("success", true, "data", Map.of("removed", true));
    }

    private static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
