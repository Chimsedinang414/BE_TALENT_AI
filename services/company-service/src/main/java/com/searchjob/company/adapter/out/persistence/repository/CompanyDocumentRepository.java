package com.searchjob.company.adapter.out.persistence.repository;

import com.searchjob.company.adapter.out.persistence.entity.CompanyDocument;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CompanyDocumentRepository extends JpaRepository<CompanyDocument, UUID> {
    List<CompanyDocument> findByCompanyIdOrderByUploadedAtDesc(UUID companyId);
    Optional<CompanyDocument> findByIdAndCompanyId(UUID id, UUID companyId);
}
