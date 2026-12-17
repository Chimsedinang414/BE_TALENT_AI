package com.searchjob.auth.adapter.in.web;

import com.searchjob.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.searchjob.auth.application.port.in.AdminUserDetailResult;
import com.searchjob.auth.application.port.in.AdminUserSearchQuery;
import com.searchjob.auth.application.port.in.AdminUserUseCases;
import com.searchjob.auth.application.port.in.LockUserResult;
import com.searchjob.auth.application.port.in.OwnedCompanySummary;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.Role;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;
import com.searchjob.auth.domain.model.UserStatus;
import com.searchjob.auth.security.SecurityConfig;
import com.searchjob.auth.security.jwt.JwtAuthenticationEntryPoint;
import com.searchjob.auth.security.jwt.JwtAuthenticationFilter;
import com.searchjob.auth.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithSecurityContextTestExecutionListener;
import org.springframework.test.context.TestExecutionListeners;
import org.springframework.test.context.support.DependencyInjectionTestExecutionListener;
import org.springframework.test.context.web.ServletTestExecutionListener;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
        controllers = {AdminUserController.class, RecruiterEmailController.class},
        properties = {
                "NOTIFICATION_LOOKUP_TOKEN=test-notification-directory-key-12345",
                "jwt.secret=dGVzdF9qd3Rfc2VjcmV0X2tleV90YWxlbnRfYWlfcGxhdGZvcm1fMjAyNg==",
                "jwt.access-token-expiration-ms=900000",
                "jwt.refresh-token-expiration-ms=604800000"
        }
)
@Import({
        SecurityConfig.class,
        JwtAuthenticationFilter.class,
        JwtAuthenticationEntryPoint.class,
        JwtTokenProvider.class,
        GlobalExceptionHandler.class,
        AdminUserControllerTest.StubBeansConfig.class
})
@TestExecutionListeners({
        DependencyInjectionTestExecutionListener.class,
        ServletTestExecutionListener.class,
        WithSecurityContextTestExecutionListener.class
})
class AdminUserControllerTest {

    @TestConfiguration
    static class StubBeansConfig {
        @Bean
        StubAdminUserUseCases adminUserUseCases() {
            return new StubAdminUserUseCases();
        }

        @Bean
        StubUserPort userPersistencePort() {
            return new StubUserPort();
        }
    }

    static class StubUserPort implements UserPersistencePort {
        final Map<UUID, User> users = new HashMap<>();

        @Override
        public Optional<User> findByEmail(String email) {
            return users.values().stream().filter(u -> u.getEmail().equals(email)).findFirst();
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
            users.put(user.getId(), user);
            return user;
        }
    }

    static class StubAdminUserUseCases implements AdminUserUseCases {
        PagedResult<User> listResult = new PagedResult<>(List.of(), 0, 20, 0, 0);
        AdminUserDetailResult detailResult;
        LockUserResult lockResult;
        User updatedUser;
        UUID deletedUserId;
        String deleteReason;
        PagedResult<UserActionLog> historyResult = new PagedResult<>(List.of(), 0, 20, 0, 0);

        @Override
        public PagedResult<User> listUsers(AdminUserSearchQuery query) {
            return listResult;
        }

        @Override
        public User getUserDetail(UUID adminId, UUID targetUserId) {
            return updatedUser;
        }

        @Override
        public AdminUserDetailResult getUserDetailWithCompanies(UUID adminId, UUID targetUserId) {
            return detailResult != null ? detailResult : new AdminUserDetailResult(updatedUser, List.of());
        }

        @Override
        public LockUserResult lockUser(UUID adminId, UUID targetUserId, String reason) {
            return lockResult;
        }

        @Override
        public User unlockUser(UUID adminId, UUID targetUserId, String reason) {
            return updatedUser;
        }

        @Override
        public void deleteUser(UUID adminId, UUID targetUserId, String reason) {
            deletedUserId = targetUserId;
            deleteReason = reason;
        }

        @Override
        public User updateUserRoles(UUID adminId, UUID targetUserId, Set<RoleName> roles, String reason) {
            return updatedUser;
        }

        @Override
        public PagedResult<UserActionLog> getUserHistory(UUID targetUserId, UserActionType action, int page, int size) {
            return historyResult;
        }
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider tokenProvider;
    @Autowired private StubAdminUserUseCases adminUserUseCases;
    @Autowired private StubUserPort userPort;

    @BeforeEach
    void resetStubs() {
        userPort.users.clear();
    }

    private String bearerFor(User user) {
        userPort.save(user);
        return "Bearer " + tokenProvider.generateAccessToken(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.extractRoleNames(),
                Set.of()
        );
    }

    @Test
    void onlyNotificationServiceCanReadActiveRecruiterEmail() throws Exception {
        UUID id = UUID.randomUUID();
        User user = new User(id, "jobs@example.test", "unused", "Recruiter", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(2L, RoleName.RECRUITER, "Recruiter", Set.of())),
                Instant.now(), Instant.now());
        String path = "/internal/notifications/recruiters/" + id + "/email";
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).header("Authorization", bearerFor(user)).header("X-Service-Token", "invalid"))
                .andExpect(status().isForbidden());
        String key = "test-notification-directory-key-12345";
        mockMvc.perform(get(path).header("X-Service-Token", key))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("jobs@example.test"))
                .andExpect(jsonPath("$.userId").value(id.toString())).andExpect(jsonPath("$.password").doesNotExist());
        user.updateRoles(Set.of(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of())), Instant.now());
        mockMvc.perform(get(path).header("X-Service-Token", key)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("Should return 401 when unauthenticated")
    void should_return401_when_unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Should return 403 when authenticated as CANDIDATE")
    void should_return403_when_candidateCallsAdminEndpoint() throws Exception {
        UUID candidateId = UUID.randomUUID();
        User candidate = new User(candidateId, "cand@example.com", "secret-hash", "Candidate", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of())),
                Instant.now(), Instant.now());

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", bearerFor(candidate)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should deny candidate access to a specific user's admin resource")
    void should_return403_when_candidateRequestsAnotherUserDetail() throws Exception {
        UUID candidateId = UUID.randomUUID();
        User candidate = new User(candidateId, "cand@example.com", "secret-hash", "Candidate", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of())),
                Instant.now(), Instant.now());

        mockMvc.perform(get("/api/v1/admin/users/{id}", UUID.randomUUID())
                        .header("Authorization", bearerFor(candidate)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should deny unmatched routes by default")
    void should_return403_when_routeHasNoAuthorizationRule() throws Exception {
        UUID candidateId = UUID.randomUUID();
        User candidate = new User(candidateId, "cand@example.com", "secret-hash", "Candidate", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of())),
                Instant.now(), Instant.now());

        mockMvc.perform(get("/unclassified")
                        .header("Authorization", bearerFor(candidate)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Should list users for ADMIN and omit passwordHash")
    void should_listUsers_when_adminAuthenticated() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "secret-hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        UUID targetId = UUID.randomUUID();
        User target = new User(targetId, "target@example.com", "secret-hash", "Target", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(1L, RoleName.CANDIDATE, "Candidate", Set.of())),
                Instant.now(), Instant.now());

        adminUserUseCases.listResult = new PagedResult<>(List.of(target), 0, 20, 1, 1);

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", bearerFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].email").value("target@example.com"))
                .andExpect(jsonPath("$.data.items[0].passwordHash").doesNotExist());
    }

    @Test
    @DisplayName("Should return 400 VALIDATION_FAILED when lock reason is too short")
    void should_return400_when_lockReasonTooShort() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());

        mockMvc.perform(patch("/api/v1/admin/users/{id}/lock", UUID.randomUUID())
                        .header("Authorization", bearerFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("Should lock user and return ownedCompanyIds")
    void should_lockUser_when_adminSendsValidReason() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        UUID targetId = UUID.randomUUID();
        User target = new User(targetId, "rec@example.com", "hash", "Rec", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(2L, RoleName.RECRUITER, "Recruiter", Set.of())),
                Instant.now(), Instant.now());
        target.lock(adminId, "Spam job posts", Instant.now());

        UUID companyId = UUID.randomUUID();
        adminUserUseCases.lockResult = new LockUserResult(
                target,
                List.of(companyId),
                List.of(new OwnedCompanySummary(companyId, "Acme Corp", "ACTIVE", "VERIFIED")));

        mockMvc.perform(patch("/api/v1/admin/users/{id}/lock", targetId)
                        .header("Authorization", bearerFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Spam job posts\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.status").value("DISABLED"))
                .andExpect(jsonPath("$.data.ownedCompanyIds[0]").value(companyId.toString()))
                .andExpect(jsonPath("$.data.ownedCompanies[0].id").value(companyId.toString()))
                .andExpect(jsonPath("$.data.ownedCompanies[0].name").value("Acme Corp"));
    }

    @Test
    @DisplayName("Should return user detail with ownedCompanies for ADMIN")
    void should_getUserDetailWithOwnedCompanies_when_adminAuthenticated() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        UUID targetId = UUID.randomUUID();
        User recruiter = new User(targetId, "rec@example.com", "hash", "Recruiter", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(2L, RoleName.RECRUITER, "Recruiter", Set.of())),
                Instant.now(), Instant.now());
        UUID companyId = UUID.randomUUID();
        adminUserUseCases.detailResult = new AdminUserDetailResult(
                recruiter,
                List.of(new OwnedCompanySummary(companyId, "TalentAI Labs", "ACTIVE", "VERIFIED")));

        mockMvc.perform(get("/api/v1/admin/users/{id}", targetId)
                        .header("Authorization", bearerFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(targetId.toString()))
                .andExpect(jsonPath("$.data.ownedCompanies[0].id").value(companyId.toString()))
                .andExpect(jsonPath("$.data.ownedCompanies[0].name").value("TalentAI Labs"))
                .andExpect(jsonPath("$.data.ownedCompanies[0].status").value("ACTIVE"));
    }

    @Test
    @DisplayName("Should soft-delete a user when an ADMIN provides a reason")
    void should_deleteUser_when_adminSendsValidReason() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        UUID targetId = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/admin/users/{id}", targetId)
                        .header("Authorization", bearerFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Policy violation\"}"))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(adminUserUseCases.deletedUserId).isEqualTo(targetId);
        org.assertj.core.api.Assertions.assertThat(adminUserUseCases.deleteReason).isEqualTo("Policy violation");
    }

    @Test
    @DisplayName("Should update user roles and fetch moderation history")
    void should_updateRolesAndFetchHistory_when_adminAuthenticated() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        UUID targetId = UUID.randomUUID();
        User updated = new User(targetId, "user@example.com", "hash", "User", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());

        adminUserUseCases.updatedUser = updated;
        adminUserUseCases.historyResult = new PagedResult<>(List.of(
                UserActionLog.create(targetId, admin, UserActionType.ROLE_UPDATE, "Promote to admin",
                        Map.of("roles", List.of("CANDIDATE")), Map.of("roles", List.of("ADMIN")), Instant.now())
        ), 0, 20, 1, 1);

        mockMvc.perform(put("/api/v1/admin/users/{id}/roles", targetId)
                        .header("Authorization", bearerFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"ADMIN\"],\"reason\":\"Promote to admin\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("ADMIN"));

        mockMvc.perform(get("/api/v1/admin/users/{id}/history", targetId)
                        .header("Authorization", bearerFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].action").value("ROLE_UPDATE"))
                .andExpect(jsonPath("$.data.items[0].actorEmail").value("admin@talentai.me"));
    }

    @Test
    @DisplayName("Should reject token issued at or before tokensValidAfter with 401")
    void should_return401_when_tokenIssuedBeforeTokensValidAfter() throws Exception {
        UUID adminId = UUID.randomUUID();
        User admin = new User(adminId, "admin@talentai.me", "hash", "Admin", null, null, null,
                UserStatus.ACTIVE, true, Set.of(new Role(3L, RoleName.ADMIN, "Admin", Set.of())),
                Instant.now(), Instant.now());
        String oldToken = bearerFor(admin);

        // Simulate role update / revocation 60 seconds in the future relative to token iat
        admin.setTokensValidAfter(Instant.now().plusSeconds(60));
        userPort.save(admin);

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", oldToken))
                .andExpect(status().isUnauthorized());
    }
}
