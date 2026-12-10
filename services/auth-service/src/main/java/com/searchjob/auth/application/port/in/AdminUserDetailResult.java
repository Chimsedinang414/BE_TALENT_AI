package com.searchjob.auth.application.port.in;

import com.searchjob.auth.domain.model.User;

import java.util.List;

/** Admin view of a user together with best-effort owned company summaries. */
public record AdminUserDetailResult(
        User user,
        List<OwnedCompanySummary> ownedCompanies
) {
    public AdminUserDetailResult {
        ownedCompanies = ownedCompanies != null ? List.copyOf(ownedCompanies) : List.of();
    }
}
