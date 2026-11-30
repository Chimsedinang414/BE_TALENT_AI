package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.List;
import java.util.UUID;

public interface CompanyQueryUseCase {
  CompanyResponse getOwn(UUID userId);

  CompanyResponse getPublic(UUID id);

  CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size);

  default CompanyPageResponse listForAdmin(
      VerificationStatus verificationStatus, CompanyStatus status, String q, int page, int size) {
    return listForAdmin(verificationStatus, page, size);
  }

  PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request);

  default List<UUID> findOwnedCompanyIds(UUID userId) {
    return List.of();
  }
}
