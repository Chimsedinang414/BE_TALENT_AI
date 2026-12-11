package com.searchjob.company.adapter.in.web;

import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import io.swagger.v3.oas.annotations.Hidden;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/api/v1/internal/companies")
public class InternalCompanyController {

    private final CompanyCommandStore companies;
    private final String expectedServiceToken;

    public InternalCompanyController(
            CompanyCommandStore companies,
            @Value("${app.internal.service-token:}") String expectedServiceToken) {
        this.companies = companies;
        this.expectedServiceToken = expectedServiceToken;
    }

    @GetMapping("/owned-by/{userId}")
    public OwnedCompaniesResponse getOwnedCompanies(
            @PathVariable UUID userId,
            @RequestHeader(value = "X-Service-Token", required = false) String providedToken) {
        verifyServiceToken(providedToken);
        List<Company> owned = companies.findOwnedCompaniesByUserId(userId);
        List<UUID> companyIds = owned.stream().map(Company::getId).toList();
        List<OwnedCompanySummary> summaries = owned.stream()
                .map(c -> new OwnedCompanySummary(
                        c.getId(),
                        c.getName(),
                        c.getStatus() != null ? c.getStatus().name() : null,
                        c.getVerificationStatus() != null ? c.getVerificationStatus().name() : null))
                .toList();
        return new OwnedCompaniesResponse(companyIds, summaries);
    }

    private void verifyServiceToken(String providedToken) {
        if (expectedServiceToken == null || expectedServiceToken.isBlank()) {
            return;
        }
        if (providedToken == null
                || !MessageDigest.isEqual(
                        expectedServiceToken.getBytes(StandardCharsets.UTF_8),
                        providedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new CompanyException(FailureType.FORBIDDEN, "FORBIDDEN", "Invalid internal service token");
        }
    }

    public record OwnedCompanySummary(UUID id, String name, String status, String verificationStatus) {}

    public record OwnedCompaniesResponse(List<UUID> companyIds, List<OwnedCompanySummary> companies) {}
}
