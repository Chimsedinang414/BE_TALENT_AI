package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.IndustryUpsertRequest;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.model.RequestContext;
import com.searchjob.company.application.port.out.AuditLogWriter;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.CompanyCommandStore;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.service.IndustryService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies framework policies at the composition boundary; the use case stays framework-free. */
@Service("industryService")
@Transactional(readOnly = true)
public class SpringIndustryService extends IndustryService {
    public SpringIndustryService(IndustryRepository industryRepository,
                           CompanyCommandStore companyRepository,
                           AuditLogWriter auditLogService, CompanyEvents eventOutbox) {
        super(industryRepository, companyRepository, auditLogService, eventOutbox);
    }

    @Override
    public List<IndustryResponse> listAll() {
        return super.listAll();
    }

    @Override
    public List<IndustryResponse> listIndustriesInCompanies() {
        return super.listIndustriesInCompanies();
    }

    @Override
    public IndustryResponse getById(Long id) {
        return super.getById(id);
    }

    @Override
    @Transactional
    public IndustryResponse create(IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest) {
        return super.create(request, adminId, servletRequest);
    }

    @Override
    @Transactional
    public IndustryResponse update(Long id, IndustryUpsertRequest request, UUID adminId, RequestContext servletRequest) {
        return super.update(id, request, adminId, servletRequest);
    }

    @Override
    @Transactional
    public void delete(Long id, UUID adminId, RequestContext servletRequest) {
        super.delete(id, adminId, servletRequest);
    }
}
