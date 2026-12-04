package com.searchjob.subscription.application.port.out;

import java.util.UUID;

/**
 * Resolves the company owned by an authenticated recruiter; fails closed on unavailable ownership.
 */
public interface CompanyOwnershipPort {
  UUID requireOwnedCompany(UUID userId);
}
