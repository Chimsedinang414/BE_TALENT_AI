package com.searchjob.company.configuration.usecase;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyPageResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanySearchResponse;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.CompanyRepository;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.application.service.CompanyService;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies framework policies at the composition boundary; the use case stays framework-free. */
@Service("companyService")
@Transactional(readOnly = true)
public class SpringCompanyService extends CompanyService {
    public SpringCompanyService(CompanyRepository companies, IndustryRepository industries, LocationRepository locations, CompanyEvents eventOutbox) {
        super(companies, industries, locations, eventOutbox);
    }

    @Override
    public CompanyResponse getOwn(UUID userId) {
        return super.getOwn(userId);
    }

    @Override
    public CompanyResponse getPublic(UUID companyId) {
        return super.getPublic(companyId);
    }

    @Override
    public CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size) {
        return super.listForAdmin(status, page, size);
    }

    @Override
    @Cacheable(cacheNames = "companySearch", key = "{#request.page,#request.size,#request.name,#request.industryId,#request.locationId,#request.minSize,#request.maxSize}")
    public PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request) {
        return super.searchCompanies(request);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "companySearch", allEntries = true)
    public CompanyResponse upsert(UUID userId, CompanyUpsertRequest request) {
        return super.upsert(userId, request);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "companySearch", allEntries = true)
    public CompanyResponse submitVerification(UUID userId) {
        return super.submitVerification(userId);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = "companySearch", allEntries = true)
    public CompanyResponse decideVerification(UUID companyId, VerificationStatus status) {
        return super.decideVerification(companyId, status);
    }

    @Override
    public List<IndustryResponse> listIndustries() {
        return super.listIndustries();
    }

    @Override
    public IndustryResponse getIndustry(Long id) {
        return super.getIndustry(id);
    }

    @Override
    public List<IndustryResponse> listIndustriesInCompanies() {
        return super.listIndustriesInCompanies();
    }

    @Override
    public List<LocationResponse> listLocations() {
        return super.listLocations();
    }
}
