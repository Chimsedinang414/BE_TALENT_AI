package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.UUID;

public interface CompanyCommandUseCase {
  CompanyResponse upsert(UUID userId, CompanyUpsertRequest request);

  CompanyResponse submitVerification(UUID userId);

  CompanyResponse decideVerification(UUID companyId, VerificationStatus status);

  default CompanyResponse suspendCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    throw new UnsupportedOperationException("suspendCompany not implemented");
  }

  default CompanyResponse restoreCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    throw new UnsupportedOperationException("restoreCompany not implemented");
  }
}
