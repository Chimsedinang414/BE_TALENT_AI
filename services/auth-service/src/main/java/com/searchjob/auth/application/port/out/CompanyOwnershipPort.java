package com.searchjob.auth.application.port.out;

import java.util.List;
import java.util.UUID;

/** Outbound port to query company ownership from company-service. */
public interface CompanyOwnershipPort {

    /**
     * Returns company IDs owned by the given user.
     * Throws {@link com.searchjob.auth.domain.exception.AuthException} (503 UPSTREAM_UNAVAILABLE) if company-service cannot be reached.
     */
    List<UUID> getOwnedCompanyIds(UUID userId);
}
