package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.User;

import java.util.List;
import java.util.UUID;

/** Result of locking a user, including best-effort owned company IDs and summaries for admin awareness. */
public record LockUserResult(
        User user,
        List<UUID> ownedCompanyIds,
        List<OwnedCompanySummary> ownedCompanies
) {
    public LockUserResult {
        ownedCompanyIds = ownedCompanyIds != null ? List.copyOf(ownedCompanyIds) : List.of();
        ownedCompanies = ownedCompanies != null ? List.copyOf(ownedCompanies) : List.of();
    }

    public LockUserResult(User user, List<UUID> ownedCompanyIds) {
        this(
                user,
                ownedCompanyIds,
                ownedCompanyIds == null
                        ? List.of()
                        : ownedCompanyIds.stream()
                                .map(id -> new OwnedCompanySummary(id, null, null, null))
                                .toList()
        );
    }
}
