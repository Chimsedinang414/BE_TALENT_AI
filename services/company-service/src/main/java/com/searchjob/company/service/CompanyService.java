package com.searchjob.company.service;

import com.searchjob.company.dto.request.CompanyUpsertRequest;
import com.searchjob.company.dto.response.*;
import com.searchjob.company.entity.*;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.*;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class CompanyService {
    private final CompanyRepository companies;
    private final IndustryRepository industries;
    private final LocationRepository locations;

    public CompanyService(CompanyRepository companies, IndustryRepository industries, LocationRepository locations) {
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
            throw new CompanyException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "Page must be non-negative and size must be between 1 and 100");
        }
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var result = status == null ? companies.findAll(pageable)
                : companies.findByVerificationStatus(status, pageable);
        return new CompanyPageResponse(result.getContent().stream().map(this::response).toList(),
                page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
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
            throw new CompanyException(HttpStatus.CONFLICT, "TAX_CODE_ALREADY_EXISTS",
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
        company.setLogoUrl(request.logoUrl());
        company.setCoverImageUrl(request.coverImageUrl());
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

    @Transactional
    public CompanyResponse submitVerification(UUID userId) {
        Company company = ownedBy(userId);
        if (company.getVerificationStatus() != VerificationStatus.UNVERIFIED
                && company.getVerificationStatus() != VerificationStatus.REJECTED) {
            throw invalidTransition();
        }
        company.setVerificationStatus(VerificationStatus.PENDING);
        return response(companies.saveAndFlush(company));
    }

    @Transactional
    public CompanyResponse decideVerification(UUID companyId, VerificationStatus status) {
        if (status != VerificationStatus.VERIFIED && status != VerificationStatus.REJECTED) {
            throw new CompanyException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "Decision must be VERIFIED or REJECTED");
        }
        Company company = find(companyId);
        if (company.getVerificationStatus() != VerificationStatus.PENDING) {
            throw invalidTransition();
        }
        company.setVerificationStatus(status);
        return response(companies.saveAndFlush(company));
    }

    public List<IndustryResponse> listIndustries() {
        return industries.findAll(Sort.by("name", "id")).stream().map(this::industryResponse).toList();
    }

    public List<LocationResponse> listLocations() {
        return locations.findAll(Sort.by("name", "id")).stream().map(this::locationResponse).toList();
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
        return new CompanyException(HttpStatus.CONFLICT, "INVALID_VERIFICATION_TRANSITION",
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
        return i == null ? null : new IndustryResponse(i.getId(), i.getName(), i.getDescription());
    }

    private LocationResponse locationResponse(Location l) {
        return l == null ? null : new LocationResponse(l.getId(), l.getName(), l.getRegion());
    }
}
