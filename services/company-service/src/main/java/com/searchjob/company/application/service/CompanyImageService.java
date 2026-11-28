package com.searchjob.company.application.service;

import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.model.ImageUploadResult;
import com.searchjob.company.application.model.UploadFile;
import com.searchjob.company.application.port.in.CompanyImageUseCase;
import com.searchjob.company.application.port.in.CompanyUseCase;
import com.searchjob.company.application.port.out.CompanyRepository;
import com.searchjob.company.application.port.out.ImageStorage;
import com.searchjob.company.application.port.out.Transactions;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.model.Company;
import java.util.Objects;
import java.util.UUID;

public class CompanyImageService implements CompanyImageUseCase {
    private final CompanyRepository companies;
    private final CompanyUseCase companyService;
    private final ImageStorage uploads;
    private final Transactions transactions;

    public CompanyImageService(CompanyRepository companies, CompanyUseCase companyService,
                               ImageStorage uploads, Transactions transactions) {
        this.companies = companies;
        this.companyService = companyService;
        this.uploads = uploads;
        this.transactions = transactions;
    }

    public CompanyResponse uploadLogo(UUID userId, UploadFile file) {
        return replace(userId, file, true);
    }

    public CompanyResponse uploadCover(UUID userId, UploadFile file) {
        return replace(userId, file, false);
    }

    private CompanyResponse replace(UUID userId, UploadFile file, boolean logo) {
        UUID companyId = Objects.requireNonNull(
                transactions.requiresNew(() -> ownedBy(userId).getId()));
        ImageUploadResult uploaded = uploads.upload(file, companyId, logo ? "logo" : "cover");
        SavedImage saved;
        try {
            saved = Objects.requireNonNull(transactions.requiresNew(() -> {
                Company company = ownedBy(userId);
                if (!companyId.equals(company.getId())) {
                    throw CompanyException.notFound("COMPANY_NOT_FOUND", "Company profile changed; retry upload");
                }
                String oldPublicId;
                if (logo) {
                    oldPublicId = company.getLogoPublicId();
                    company.setLogoUrl(uploaded.secureUrl());
                    company.setLogoPublicId(uploaded.publicId());
                } else {
                    oldPublicId = company.getCoverImagePublicId();
                    company.setCoverImageUrl(uploaded.secureUrl());
                    company.setCoverImagePublicId(uploaded.publicId());
                }
                companies.saveAndFlush(company);
                return new SavedImage(oldPublicId, companyService.getOwn(userId));
            }));
        } catch (RuntimeException ex) {
            // Includes failures during commit, not only flush.
            uploads.deleteQuietly(uploaded.publicId());
            throw ex;
        }
        // Do not remove the previous image until the new database state commits.
        uploads.deleteQuietly(saved.oldPublicId());
        return saved.company();
    }

    private Company ownedBy(UUID userId) {
        return companies.findByUserId(userId).orElseThrow(() ->
                CompanyException.notFound("COMPANY_NOT_FOUND", "Company profile not found"));
    }

    private record SavedImage(String oldPublicId, CompanyResponse company) {}
}
