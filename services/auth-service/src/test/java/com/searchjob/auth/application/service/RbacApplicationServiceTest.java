package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.exception.ResourceNotFoundException;
import com.searchjob.auth.domain.model.Permission;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RbacApplicationServiceTest {

    private InMemoryUserPort userPort;
    private RbacApplicationService rbacService;

    @BeforeEach
    void setUp() {
        userPort = new InMemoryUserPort();
        rbacService = new RbacApplicationService(userPort);
    }

    @Test
    @DisplayName("Should grant every resource:action for ADMIN role")
    void should_allowEverything_when_userIsAdmin() {
        Role adminRole = new Role(1L, RoleName.ADMIN, "Admin", Set.of());
        User admin = userPort.save(User.registerLocal("admin@example.com", "hash", "Admin", adminRole));

        assertThat(rbacService.checkPermission(admin.getId(), "job_post", "delete")).isTrue();
        assertThat(rbacService.checkPermission(admin.getId(), "billing", "manage")).isTrue();
    }

    @Test
    @DisplayName("Should match exact permission, resource wildcard, and user:manage")
    void should_matchExactAndWildcardPermissions() {
        Permission readJobs = new Permission(1L, "job_post", "read", "Read jobs");
        Permission writeApps = new Permission(2L, "application", "*", "Manage apps");
        Role recruiter = new Role(2L, RoleName.RECRUITER, "Recruiter", Set.of(readJobs, writeApps));
        User user = userPort.save(User.registerLocal("rec@example.com", "hash", "Recruiter", recruiter));

        assertThat(rbacService.checkPermission(user.getId(), "JOB_POST", "read")).isTrue();
        assertThat(rbacService.checkPermission(user.getId(), "application", "approve")).isTrue();
        assertThat(rbacService.checkPermission(user.getId(), "job_post", "delete")).isFalse();

        Permission userManage = new Permission(3L, "user", "manage", "Super user manager");
        Role managerRole = new Role(3L, RoleName.CANDIDATE, "Manager", Set.of(userManage));
        User manager = userPort.save(User.registerLocal("mgr@example.com", "hash", "Manager", managerRole));
        assertThat(rbacService.checkPermission(manager.getId(), "audit", "read")).isTrue();
    }

    @Test
    @DisplayName("Should throw ResourceNotFoundException when checking permission of unknown user")
    void should_throwResourceNotFound_when_userMissing() {
        UUID missingId = UUID.randomUUID();
        assertThatThrownBy(() -> rbacService.checkPermission(missingId, "job_post", "read"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static final class InMemoryUserPort implements UserPersistencePort {
        private final Map<UUID, User> users = new HashMap<>();

        @Override
        public Optional<User> findByEmail(String email) {
            return users.values().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst();
        }

        @Override
        public boolean existsByEmail(String email) {
            return findByEmail(email).isPresent();
        }

        @Override
        public Optional<User> findById(UUID id) {
            return Optional.ofNullable(users.get(id));
        }

        @Override
        public User save(User user) {
            if (user.getId() == null) {
                user.setId(UUID.randomUUID());
            }
            users.put(user.getId(), user);
            return user;
        }
    }
}
