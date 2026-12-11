package com.searchjob.auth.adapter.in.web.dto.response;

import com.searchjob.auth.application.port.in.LockUserResult;
import com.searchjob.auth.application.port.in.OwnedCompanySummary;

import java.util.List;
import java.util.UUID;

/** Response payload for locking a user, including best-effort owned company IDs and summaries. */
public record LockUserResponse(
        AdminUserDetailResponse user,
        List<UUID> ownedCompanyIds,
        List<OwnedCompanySummary> ownedCompanies
) {
    public static LockUserResponse from(LockUserResult result) {
        return new LockUserResponse(
                AdminUserDetailResponse.from(result.user(), result.ownedCompanies()),
                result.ownedCompanyIds(),
                result.ownedCompanies()
        );
    }
}
