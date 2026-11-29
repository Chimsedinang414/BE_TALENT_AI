package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.port.out.*;
import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service("companyService")
@Transactional
public class SpringCompanyService extends CompanyService {
  public SpringCompanyService(
      CompanyCommandStore companies,
      IndustryRepository industries,
      LocationRepository locations,
      CompanyEvents events) {
    super(companies, industries, locations, events);
  }

  @Override
  public CompanyResponse upsert(UUID userId, CompanyUpsertRequest request) {
    return super.upsert(userId, request);
  }

  @Override
  public CompanyResponse submitVerification(UUID userId) {
    return super.submitVerification(userId);
  }

  @Override
  public CompanyResponse decideVerification(UUID id, VerificationStatus status) {
    return super.decideVerification(id, status);
  }
}
