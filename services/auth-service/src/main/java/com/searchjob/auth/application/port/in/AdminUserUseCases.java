package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Inbound use cases for administrative user management. */
public interface AdminUserUseCases {

    PagedResult<User> listUsers(AdminUserSearchQuery query);

    User getUserDetail(UUID adminId, UUID targetUserId);

    default AdminUserDetailResult getUserDetailWithCompanies(UUID adminId, UUID targetUserId) {
        return new AdminUserDetailResult(getUserDetail(adminId, targetUserId), List.of());
    }

    LockUserResult lockUser(UUID adminId, UUID targetUserId, String reason);

    User unlockUser(UUID adminId, UUID targetUserId, String reason);

    void deleteUser(UUID adminId, UUID targetUserId, String reason);

    User updateUserRoles(UUID adminId, UUID targetUserId, Set<RoleName> roles, String reason);

    PagedResult<UserActionLog> getUserHistory(UUID targetUserId, UserActionType action, int page, int size);
}
