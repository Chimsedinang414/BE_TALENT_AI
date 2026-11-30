package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.User;

import java.util.List;
import java.util.UUID;

/** Result of locking a user, including best-effort owned company IDs for admin awareness. */
public record LockUserResult(
        User user,
        List<UUID> ownedCompanyIds
) {
}
