package com.searchjob.company.repository;

import com.searchjob.company.entity.CompanyDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CompanyDocumentRepository extends JpaRepository<CompanyDocument, UUID> {
    List<CompanyDocument> findByCompanyIdOrderByUploadedAtDesc(UUID companyId);
    Optional<CompanyDocument> findByIdAndCompanyId(UUID id, UUID companyId);
}
