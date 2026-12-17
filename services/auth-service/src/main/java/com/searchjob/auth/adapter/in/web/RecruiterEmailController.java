package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.UserStatus;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Internal notification-service lookup. No public gateway route. */
@Hidden
@RestController
public class RecruiterEmailController {
    private final UserPersistencePort users;

    public RecruiterEmailController(UserPersistencePort users) {
        this.users = users;
    }

    public record Recipient(UUID userId, String email) {}

    @GetMapping(value = "/internal/notifications/recruiters/{id}/email", produces = "application/json")
    public ResponseEntity<Recipient> lookup(@PathVariable UUID id) {
        return users.findById(id)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE && user.hasRole(RoleName.RECRUITER))
                .filter(user -> user.getEmail() != null && !user.getEmail().isBlank())
                .map(user -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
                        .body(new Recipient(id, user.getEmail())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
