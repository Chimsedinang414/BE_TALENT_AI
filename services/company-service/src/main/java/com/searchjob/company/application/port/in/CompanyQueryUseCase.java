package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.response.*;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.UUID;

public interface CompanyQueryUseCase {
  CompanyResponse getOwn(UUID userId);

  CompanyResponse getPublic(UUID id);

  CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size);

  PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request);
}
