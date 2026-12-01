package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanyResponseMapper;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.in.CompanyCommandUseCase;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.Industry;
import com.searchjob.company.domain.model.Location;
import com.searchjob.company.domain.model.VerificationStatus;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class CompanyService implements CompanyCommandUseCase {

  private final CompanyEvents eventOutbox;
  private final CompanyCommandStore companies;
  private final IndustryRepository industries;
  private final LocationRepository locations;
  private final AuditLogWriter auditLogWriter;

  public CompanyService(
      CompanyCommandStore companies,
      IndustryRepository industries,
      LocationRepository locations,
      CompanyEvents eventOutbox) {
    this(companies, industries, locations, eventOutbox, null);
  }

  public CompanyService(
      CompanyCommandStore companies,
      IndustryRepository industries,
      LocationRepository locations,
      CompanyEvents eventOutbox,
      AuditLogWriter auditLogWriter) {
    this.eventOutbox = eventOutbox;
    this.companies = companies;
    this.industries = industries;
    this.locations = locations;
    this.auditLogWriter = auditLogWriter;
  }

  public CompanyResponse upsert(UUID userId, CompanyUpsertRequest request) {
    Company company =
        companies
            .findByUserId(userId)
            .orElseGet(
                () -> {
                  Company created = new Company();
                  created.setUserId(userId);
                  return created;
                });
    if (company.isSuspended()) {
      throw suspendedForOwner();
    }
    boolean duplicateTaxCode =
        company.getId() == null
            ? companies.existsByTaxCode(request.taxCode())
            : companies.existsByTaxCodeAndIdNot(request.taxCode(), company.getId());
    if (duplicateTaxCode) {
      throw new CompanyException(
          FailureType.CONFLICT,
          "TAX_CODE_ALREADY_EXISTS",
          "Tax code is already used by another company");
    }
    Location location =
        request.locationId() == null
            ? null
            : locations
                .findById(request.locationId())
                .orElseThrow(
                    () -> CompanyException.notFound("LOCATION_NOT_FOUND", "Location not found"));
    Industry industry =
        request.industryId() == null
            ? null
            : industries
                .findById(request.industryId())
                .orElseThrow(
                    () -> CompanyException.notFound("INDUSTRY_NOT_FOUND", "Industry not found"));

    // Changing legal identity invalidates an existing or pending verification.
    if (!Objects.equals(company.getName(), request.name())
        || !Objects.equals(company.getTaxCode(), request.taxCode())) {
      company.setVerificationStatus(VerificationStatus.UNVERIFIED);
    }
    company.setName(request.name());
    company.setDescription(request.description());
    company.setTaxCode(request.taxCode());
    company.setWebsite(request.website());
    company.setCompanySize(request.companySize());
    company.setFoundedYear(request.foundedYear());
    company.setContactEmail(request.contactEmail());
    company.setContactPhone(request.contactPhone());
    company.setAddress(request.address());
    company.setLocation(location);
    company.setIndustry(industry);
    return response(companies.saveAndFlush(company));
  }

  public CompanyResponse submitVerification(UUID userId) {
    Company company = ownedBy(userId);
    if (company.isSuspended()) {
      throw suspendedForOwner();
    }
    if (company.getVerificationStatus() != VerificationStatus.UNVERIFIED
        && company.getVerificationStatus() != VerificationStatus.REJECTED) {
      throw invalidTransition();
    }
    company.setVerificationStatus(VerificationStatus.PENDING);
    return response(companies.saveAndFlush(company));
  }

  public CompanyResponse decideVerification(UUID companyId, VerificationStatus status) {
    if (status != VerificationStatus.VERIFIED && status != VerificationStatus.REJECTED) {
      throw new CompanyException(
          FailureType.BAD_REQUEST, "VALIDATION_FAILED", "Decision must be VERIFIED or REJECTED");
    }
    Company company = find(companyId);
    if (company.isSuspended()) {
      throw new CompanyException(
          FailureType.CONFLICT,
          "COMPANY_SUSPENDED",
          "Suspended company must be restored before verification decision");
    }
    if (company.getVerificationStatus() != VerificationStatus.PENDING) {
      throw invalidTransition();
    }
    company.setVerificationStatus(status);
    Company saved = companies.saveAndFlush(company);
    eventOutbox.recordVerification(saved);
    return response(saved);
  }

  @Override
  public CompanyResponse suspendCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    String normalizedReason = normalizeReason(reason);
    Objects.requireNonNull(auditLogWriter, "Audit logging is required for company moderation");
    Company company = companies.findByIdForUpdate(companyId)
        .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
    if (company.isSuspended()) {
      throw new CompanyException(
          FailureType.CONFLICT, "COMPANY_ALREADY_SUSPENDED", "Company is already suspended");
    }
    company.suspend(adminId, normalizedReason, Instant.now());
    Company saved = companies.saveAndFlush(company);
    auditLogWriter.record(
        adminId,
        "ROLE_ADMIN",
        "SUSPEND",
        "COMPANY",
        companyId.toString(),
        normalizedReason,
        CompanyStatus.ACTIVE.name(),
        CompanyStatus.SUSPENDED.name(),
        context);
    eventOutbox.recordSuspension(saved);
    return response(saved);
  }

  @Override
  public CompanyResponse restoreCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    String normalizedReason = normalizeReason(reason);
    Objects.requireNonNull(auditLogWriter, "Audit logging is required for company moderation");
    Company company = companies.findByIdForUpdate(companyId)
        .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
    if (!company.isSuspended()) {
      throw new CompanyException(
          FailureType.CONFLICT, "COMPANY_NOT_SUSPENDED", "Company is not suspended");
    }
    company.restore();
    Company saved = companies.saveAndFlush(company);
    auditLogWriter.record(
        adminId,
        "ROLE_ADMIN",
        "RESTORE",
        "COMPANY",
        companyId.toString(),
        normalizedReason,
        CompanyStatus.SUSPENDED.name(),
        CompanyStatus.ACTIVE.name(),
        context);
    eventOutbox.recordRestoration(saved);
    return response(saved);
  }

  private static String normalizeReason(String reason) {
    if (reason == null || reason.isBlank()) {
      throw new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED", "Reason is required");
    }
    String trimmed = reason.strip();
    if (trimmed.length() < 5 || trimmed.length() > 500) {
      throw new CompanyException(
          FailureType.BAD_REQUEST, "VALIDATION_FAILED", "Reason must be between 5 and 500 characters");
    }
    return trimmed;
  }

  public static CompanyException suspendedForOwner() {
    return new CompanyException(
        FailureType.FORBIDDEN, "COMPANY_SUSPENDED", "Company is currently suspended");
  }

  private Company ownedBy(UUID userId) {
    return companies
        .findByUserId(userId)
        .orElseThrow(
            () -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company profile not found"));
  }

  private Company find(UUID id) {
    return companies
        .findById(id)
        .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
  }

  private CompanyException invalidTransition() {
    return new CompanyException(
        FailureType.CONFLICT,
        "INVALID_VERIFICATION_TRANSITION",
        "Current verification status does not allow this action");
  }

  public CompanyResponse response(Company company) {
    return com.searchjob.company.application.dto.response.CompanyResponseMapper.from(
        company,
        company.getIndustry() == null
            ? 0
            : companies.countByIndustryId(company.getIndustry().getId()));
  }
}
