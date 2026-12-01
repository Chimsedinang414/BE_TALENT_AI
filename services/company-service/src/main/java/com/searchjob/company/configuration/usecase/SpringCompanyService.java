package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.model.RequestContext;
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
      CompanyEvents events,
      AuditLogWriter auditLogWriter) {
    super(companies, industries, locations, events, auditLogWriter);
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

  @Override
  public CompanyResponse suspendCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    return super.suspendCompany(companyId, adminId, reason, context);
  }

  @Override
  public CompanyResponse restoreCompany(UUID companyId, UUID adminId, String reason, RequestContext context) {
    return super.restoreCompany(companyId, adminId, reason, context);
  }
}
