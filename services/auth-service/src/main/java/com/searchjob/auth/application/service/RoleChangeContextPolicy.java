package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.out.CompanyOwnershipPort;
import com.searchjob.auth.domain.exception.AuthDomainStatus;
import com.searchjob.auth.domain.exception.AuthException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Evaluates company ownership context independently from role-based authorization. */
final class RoleChangeContextPolicy {

    private final CompanyOwnershipPort companyOwnershipPort;

    RoleChangeContextPolicy(CompanyOwnershipPort companyOwnershipPort) {
        this.companyOwnershipPort = companyOwnershipPort;
    }

    void assertRecruiterRoleCanBeRemoved(UUID targetUserId) {
        List<UUID> ownedCompanies = companyOwnershipPort.getOwnedCompanyIds(targetUserId);
        if (!ownedCompanies.isEmpty()) {
            throw new AuthException(
                    "USER_OWNS_COMPANY",
                    "User still owns active companies; transfer ownership before removing RECRUITER role",
                    AuthDomainStatus.CONFLICT,
                    Map.of("companyIds", ownedCompanies)
            );
        }
    }
}
