package com.searchjob.auth.application.port.out;

import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;

import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for user accounts. */
public interface UserPersistencePort {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    Optional<User> findById(UUID id);

    default Optional<User> findByIdForUpdate(UUID id) {
        return findById(id);
    }

    User save(User user);

    default PagedResult<User> searchUsers(
            String q,
            RoleName role,
            UserStatus status,
            Boolean locked,
            int page,
            int size,
            String sortField,
            boolean ascending) {
        throw new UnsupportedOperationException("searchUsers is not implemented");
    }

    default long countActiveAdminsExcluding(UUID excludedUserId) {
        throw new UnsupportedOperationException("countActiveAdminsExcluding is not implemented");
    }

    default void acquireAdminSetAdvisoryLock() {
        // No-op for in-memory test stubs
    }
}
