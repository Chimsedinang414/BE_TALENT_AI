package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyPageResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanySearchResponse;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.List;
import java.util.UUID;

public interface CompanyUseCase {
    CompanyResponse getOwn(UUID userId);
    CompanyResponse getPublic(UUID companyId);
    CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size);
    PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request);
    CompanyResponse upsert(UUID userId, CompanyUpsertRequest request);
    CompanyResponse submitVerification(UUID userId);
    CompanyResponse decideVerification(UUID companyId, VerificationStatus status);
    List<IndustryResponse> listIndustries();
    IndustryResponse getIndustry(Long id);
    List<IndustryResponse> listIndustriesInCompanies();
    List<LocationResponse> listLocations();
}
