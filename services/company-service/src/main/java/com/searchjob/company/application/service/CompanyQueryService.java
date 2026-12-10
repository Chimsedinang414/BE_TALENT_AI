package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.*;
import com.searchjob.company.application.port.in.CompanyQueryUseCase;
import com.searchjob.company.application.port.out.CompanyQueries;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.UUID;

public final class CompanyQueryService implements CompanyQueryUseCase {
  private final CompanyQueries queries;

  public CompanyQueryService(CompanyQueries queries) {
    this.queries = queries;
  }

  public CompanyResponse getOwn(UUID userId) {
    return queries
        .findByOwner(userId)
        .orElseThrow(
            () -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company profile not found"));
  }

  public CompanyResponse getPublic(UUID id) {
    return queries
        .findById(id)
        .filter(c -> c.status() != CompanyStatus.SUSPENDED)
        .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
  }

  public CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size) {
    return listForAdmin(status, null, null, page, size);
  }

  @Override
  public CompanyPageResponse listForAdmin(
      VerificationStatus verificationStatus, CompanyStatus status, String q, int page, int size) {
    validate(page, size);
    var result =
        queries.list(verificationStatus, status, q, PageQuery.of(page, size, "-createdAt", "-id"));
    return new CompanyPageResponse(
        result.content(), page, size, result.totalElements(), result.getTotalPages());
  }

  @Override
  public AdminCompanyPageResponse listAdminCompanies(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      int page,
      int size) {
    validate(page, size);
    var result =
        queries.listAdmin(
            verificationStatus,
            status,
            ownerUserId,
            q,
            PageQuery.of(page, size, "-createdAt", "-id"));
    return new AdminCompanyPageResponse(
        result.content(), page, size, result.totalElements(), result.getTotalPages());
  }

  @Override
  public AdminCompanyResponse getAdminById(UUID id) {
    return queries
        .findAdminById(id)
        .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
  }

  public PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request) {
    validate(request.getPage(), request.getSize());
    if (request.getMinSize() != null
        && request.getMaxSize() != null
        && request.getMinSize() > request.getMaxSize())
      throw new CompanyException(
          com.searchjob.company.domain.exception.FailureType.BAD_REQUEST,
          "VALIDATION_FAILED",
          "minSize must be <= maxSize");
    return queries.search(
        request, PageQuery.of(request.getPage(), request.getSize(), "name", "id"));
  }

  private static void validate(int page, int size) {
    if (page < 0 || page > 10000 || size < 1 || size > 100)
      throw new CompanyException(
          com.searchjob.company.domain.exception.FailureType.BAD_REQUEST,
          "VALIDATION_FAILED",
          "Invalid pagination");
  }
}
