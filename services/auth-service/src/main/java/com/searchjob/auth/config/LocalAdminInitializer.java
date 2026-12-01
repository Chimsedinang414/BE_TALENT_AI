package com.searchjob.auth.config;

import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.application.port.out.RolePersistencePort;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

/** Opt-in development bootstrap. Never resets or promotes an existing account. */
@Component
@Profile("local-admin")
@Order(100)
public class LocalAdminInitializer implements CommandLineRunner {
    private final UserPersistencePort users;
    private final RolePersistencePort roles;
    private final PasswordEncoder encoder;
    private final String email;
    private final String password;

    public LocalAdminInitializer(UserPersistencePort users, RolePersistencePort roles, PasswordEncoder encoder,
            @Value("${ADMIN_DEV_EMAIL:}") String email,
            @Value("${ADMIN_DEV_PASSWORD:}") String password) {
        this.users = users;
        this.roles = roles;
        this.encoder = encoder;
        this.email = email;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (!email.matches("admin\\.local(?:\\.[a-z0-9]+)?@talentai\\.test")
                || password.length() < 8 || password.length() > 100) {
            throw new IllegalStateException("local-admin requires a local development email and a valid ADMIN_DEV_PASSWORD");
        }
        // An existing dev account may have been renamed and its password changed.
        // Startup must never overwrite its credentials, roles or status.
        if (users.existsByEmail(email)) return;
        if (!email.matches("admin\\.local\\.[a-z0-9]+@talentai\\.test") || password.length() < 16) {
            throw new IllegalStateException("Creating a local admin requires a generated email and a strong password");
        }
        var role = roles.findByName(RoleName.ADMIN)
                .orElseThrow(() -> new IllegalStateException("ADMIN role must be initialized before the local admin"));
        var user = new User();
        user.setEmail(email);
        user.setPasswordHash(encoder.encode(password));
        user.setDisplayName("Local development admin");
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setRoles(new HashSet<>(Set.of(role)));
        users.save(user);
    }
}
