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

  default AdminCompanyPageResponse listAdminCompanies(
      VerificationStatus verificationStatus,
      CompanyStatus status,
      UUID ownerUserId,
      String q,
      int page,
      int size) {
    var result = listForAdmin(verificationStatus, status, q, page, size);
    return new AdminCompanyPageResponse(
        result.content().stream().map(c -> AdminCompanyResponse.from(c, null)).toList(),
        result.page(),
        result.size(),
        result.totalElements(),
        result.totalPages());
  }

  default AdminCompanyResponse getAdminById(UUID id) {
    return AdminCompanyResponse.from(getPublic(id), null);
  }

  PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request);

  default List<UUID> findOwnedCompanyIds(UUID userId) {
    return List.of();
  }
}
