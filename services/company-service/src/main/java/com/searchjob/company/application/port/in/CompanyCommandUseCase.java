package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.UUID;

public interface CompanyCommandUseCase {
  CompanyResponse upsert(UUID userId, CompanyUpsertRequest request);

  CompanyResponse submitVerification(UUID userId);

  CompanyResponse decideVerification(UUID companyId, VerificationStatus status);
}
