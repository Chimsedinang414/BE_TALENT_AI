package com.searchjob.company.application.port.out;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.*;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.Optional;
import java.util.UUID;

/** Read-side values only: no managed entity or command aggregate crosses this port. */
public interface CompanyQueries {
  Optional<CompanyResponse> findById(UUID id);

  Optional<CompanyResponse> findByOwner(UUID userId);

  PageResult<CompanyResponse> list(VerificationStatus status, PageQuery page);

  default PageResult<CompanyResponse> list(
      VerificationStatus verificationStatus, CompanyStatus status, String q, PageQuery page) {
    return list(verificationStatus, page);
  }

  default Optional<AdminCompanyResponse> findAdminById(UUID id) {
    return findById(id).map(c -> AdminCompanyResponse.from(c, null));
  }

  default PageResult<AdminCompanyResponse> listAdmin(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      PageQuery page) {
    var result = list(verificationStatus, status, q, page);
    return new PageResult<>(
        result.content().stream().map(c -> AdminCompanyResponse.from(c, null)).toList(),
        result.totalElements(),
        page);
  }

  PageResult<CompanySearchResponse> search(CompanySearchRequest request, PageQuery page);
}
