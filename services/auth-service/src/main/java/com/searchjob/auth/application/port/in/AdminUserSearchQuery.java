package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.UserStatus;

/** Query filter and pagination parameters for admin user listing. */
public record AdminUserSearchQuery(
        String q,
        RoleName role,
        UserStatus status,
        Boolean locked,
        int page,
        int size,
        String sort
) {
}
