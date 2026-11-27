package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.request.CompanySearchRequest;
import com.searchjob.company.application.dto.request.CompanyUpsertRequest;
import com.searchjob.company.application.dto.response.CompanyPageResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanySearchResponse;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.model.PageQuery;
import com.searchjob.company.application.model.PageResult;
import com.searchjob.company.application.port.in.CompanyUseCase;
import com.searchjob.company.application.port.out.CompanyEvents;
import com.searchjob.company.application.port.out.CompanyRepository;
import com.searchjob.company.application.port.out.IndustryRepository;
import com.searchjob.company.application.port.out.LocationRepository;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.exception.FailureType;
import com.searchjob.company.domain.model.Company;
import com.searchjob.company.domain.model.Industry;
import com.searchjob.company.domain.model.Location;
import com.searchjob.company.domain.model.VerificationStatus;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public class CompanyService implements CompanyUseCase {

    private final CompanyEvents eventOutbox;
    private final CompanyRepository companies;
    private final IndustryRepository industries;
    private final LocationRepository locations;
    public CompanyService(CompanyRepository companies, IndustryRepository industries, LocationRepository locations, CompanyEvents eventOutbox) {
        this.eventOutbox = eventOutbox;
        this.companies = companies;
        this.industries = industries;
        this.locations = locations;
    }

    public CompanyResponse getOwn(UUID userId) {
        return response(ownedBy(userId));
    }

    public CompanyResponse getPublic(UUID companyId) {
        return response(find(companyId));
    }

    public CompanyPageResponse listForAdmin(VerificationStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED",
                    "Page must be non-negative and size must be between 1 and 100");
        }
        var pageable = PageQuery.of(page, size, "-createdAt", "-id");
        var result = status == null ? companies.findAll(pageable)
                : companies.findByVerificationStatus(status, pageable);
        return new CompanyPageResponse(result.getContent().stream().map(this::response).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    public PageResult<CompanySearchResponse> searchCompanies(CompanySearchRequest request) {
        if (request.getMinSize() != null
                && request.getMaxSize() != null
                && request.getMinSize() > request.getMaxSize()) {

            throw new IllegalArgumentException("minSize must be <= maxSize");
        }

        PageQuery pageable = PageQuery.of(request.getPage(), request.getSize(), "name", "id");

        // Query database and convert to DTO
        return companies
                .search(request, pageable)
                .map(this::toResponse);
    }

    public CompanyResponse upsert(UUID userId, CompanyUpsertRequest request) {
        Company company = companies.findByUserId(userId).orElseGet(() -> {
            Company created = new Company();
            created.setUserId(userId);
            return created;
        });
        boolean duplicateTaxCode = company.getId() == null
                ? companies.existsByTaxCode(request.taxCode())
                : companies.existsByTaxCodeAndIdNot(request.taxCode(), company.getId());
        if (duplicateTaxCode) {
            throw new CompanyException(FailureType.CONFLICT, "TAX_CODE_ALREADY_EXISTS",
                    "Tax code is already used by another company");
        }
        Location location = request.locationId() == null ? null : locations.findById(request.locationId())
                .orElseThrow(() -> CompanyException.notFound("LOCATION_NOT_FOUND", "Location not found"));
        Industry industry = request.industryId() == null ? null : industries.findById(request.industryId())
                .orElseThrow(() -> CompanyException.notFound("INDUSTRY_NOT_FOUND", "Industry not found"));

        // Changing legal identity invalidates an existing or pending verification.
        if (!Objects.equals(company.getName(), request.name())
                || !Objects.equals(company.getTaxCode(), request.taxCode())) {
            company.setVerificationStatus(VerificationStatus.UNVERIFIED);
        }
        company.setName(request.name());
        company.setDescription(request.description());
        company.setTaxCode(request.taxCode());
        company.setWebsite(request.website());
        company.setCompanySize(request.companySize());
        company.setFoundedYear(request.foundedYear());
        company.setContactEmail(request.contactEmail());
        company.setContactPhone(request.contactPhone());
        company.setAddress(request.address());
        company.setLocation(location);
        company.setIndustry(industry);
        return response(companies.saveAndFlush(company));
    }

    public CompanyResponse submitVerification(UUID userId) {
        Company company = ownedBy(userId);
        if (company.getVerificationStatus() != VerificationStatus.UNVERIFIED
                && company.getVerificationStatus() != VerificationStatus.REJECTED) {
            throw invalidTransition();
        }
        company.setVerificationStatus(VerificationStatus.PENDING);
        return response(companies.saveAndFlush(company));
    }

    public CompanyResponse decideVerification(UUID companyId, VerificationStatus status) {
        if (status != VerificationStatus.VERIFIED && status != VerificationStatus.REJECTED) {
            throw new CompanyException(FailureType.BAD_REQUEST, "VALIDATION_FAILED",
                    "Decision must be VERIFIED or REJECTED");
        }
        Company company = find(companyId);
        if (company.getVerificationStatus() != VerificationStatus.PENDING) {
            throw invalidTransition();
        }
        company.setVerificationStatus(status);
        Company saved = companies.saveAndFlush(company);
        eventOutbox.recordVerification(saved);
        return response(saved);
    }

    public List<IndustryResponse> listIndustries() {
        return industries.findAll(List.of("name", "id")).stream().map(this::industryResponse).toList();
    }

    public IndustryResponse getIndustry(Long id) {
        Industry i = industries.findById(id)
                .orElseThrow(() -> CompanyException.notFound("INDUSTRY_NOT_FOUND", "Industry not found"));
        return industryResponse(i);
    }

    public List<IndustryResponse> listIndustriesInCompanies() {
        return industries.findAll(List.of("name", "id")).stream()
                .map(this::industryResponse)
                .filter(res -> res.companyCount() != null && res.companyCount() > 0)
                .toList();
    }

    public List<LocationResponse> listLocations() {
        return locations.findAll(List.of("name", "id")).stream().map(this::locationResponse).toList();
    }

    private Company ownedBy(UUID userId) {
        return companies.findByUserId(userId)
                .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company profile not found"));
    }

    private Company find(UUID id) {
        return companies.findById(id)
                .orElseThrow(() -> CompanyException.notFound("COMPANY_NOT_FOUND", "Company not found"));
    }

    private CompanyException invalidTransition() {
        return new CompanyException(FailureType.CONFLICT, "INVALID_VERIFICATION_TRANSITION",
                "Current verification status does not allow this action");
    }

    private CompanyResponse response(Company c) {
        return new CompanyResponse(c.getId(), c.getName(), c.getVerificationStatus(), c.getLogoUrl(),
                c.getCoverImageUrl(), c.getDescription(), c.getTaxCode(), c.getWebsite(),
                c.getCompanySize(), c.getFoundedYear(), c.getContactEmail(), c.getContactPhone(),
                c.getAddress(), locationResponse(c.getLocation()), industryResponse(c.getIndustry()),
                c.getCreatedAt(), c.getUpdatedAt(), c.getVersion());
    }

    private IndustryResponse industryResponse(Industry i) {
        if (i == null) return null;
        long count = companies.countByIndustryId(i.getId());
        return new IndustryResponse(i.getId(), i.getName(), i.getDescription(), count);
    }

    private LocationResponse locationResponse(Location l) {
        return l == null ? null : new LocationResponse(l.getId(), l.getName(), l.getRegion());
    }

    private CompanySearchResponse toResponse(Company company) {

        return new CompanySearchResponse(
                company.getId(),
                company.getName(),
                company.getLogoUrl(),
                company.getDescription(),
                company.getWebsite(),
                company.getCompanySize(),
                company.getAddress(),
                company.getIndustry() != null
                        ? company.getIndustry().getId() : null,
                company.getLocation() != null
                        ? company.getLocation().getId() : null
        );
    }
}
