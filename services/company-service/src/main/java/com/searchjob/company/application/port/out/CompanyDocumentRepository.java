package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.CompanyDocument;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CompanyDocumentRepository {
    List<CompanyDocument> findByCompanyIdOrderByUploadedAtDesc(UUID companyId);
    Optional<CompanyDocument> findByIdAndCompanyId(UUID id, UUID companyId);
    Optional<CompanyDocument> findById(UUID id);
    CompanyDocument save(CompanyDocument document);
    void delete(CompanyDocument document);
}
