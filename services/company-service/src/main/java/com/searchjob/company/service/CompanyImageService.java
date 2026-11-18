package com.searchjob.company.service;

import com.searchjob.company.dto.response.CompanyResponse;
import com.searchjob.company.entity.Company;
import com.searchjob.company.exception.CompanyException;
import com.searchjob.company.repository.CompanyRepository;
import com.searchjob.company.utils.ImageUploadResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.Objects;
import java.util.UUID;

@Service
public class CompanyImageService {
    private final CompanyRepository companies;
    private final CompanyService companyService;
    private final CloudinaryUploadService uploads;
    private final TransactionTemplate transactions;

    public CompanyImageService(CompanyRepository companies, CompanyService companyService,
                               CloudinaryUploadService uploads, PlatformTransactionManager manager) {
        this.companies = companies;
        this.companyService = companyService;
        this.uploads = uploads;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public CompanyResponse uploadLogo(UUID userId, MultipartFile file) {
        return replace(userId, file, true);
    }

    public CompanyResponse uploadCover(UUID userId, MultipartFile file) {
        return replace(userId, file, false);
    }

    private CompanyResponse replace(UUID userId, MultipartFile file, boolean logo) {
        UUID companyId = Objects.requireNonNull(
                transactions.execute(status -> ownedBy(userId).getId()));
        ImageUploadResult uploaded = uploads.upload(file, companyId, logo ? "logo" : "cover");
        SavedImage saved;
        try {
            saved = Objects.requireNonNull(transactions.execute(status -> {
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
