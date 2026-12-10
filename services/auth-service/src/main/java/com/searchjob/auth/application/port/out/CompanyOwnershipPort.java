package com.searchjob.auth.application.port.out;

import com.searchjob.auth.application.port.in.OwnedCompanySummary;

import java.util.List;
import java.util.UUID;

/** Outbound port to query company ownership from company-service. */
public interface CompanyOwnershipPort {

    /**
     * Returns company IDs owned by the given user.
     * Throws {@link com.searchjob.auth.domain.exception.AuthException} (503 UPSTREAM_UNAVAILABLE) if company-service cannot be reached.
     */
    List<UUID> getOwnedCompanyIds(UUID userId);

    /**
     * Returns company summaries owned by the given user.
     * Defaults to wrapping {@link #getOwnedCompanyIds(UUID)} for compatibility with existing implementations/stubs.
     */
    default List<OwnedCompanySummary> getOwnedCompanies(UUID userId) {
        return getOwnedCompanyIds(userId).stream()
                .map(id -> new OwnedCompanySummary(id, null, null, null))
                .toList();
    }
}
