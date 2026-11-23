package com.searchjob.company.repository;

import com.searchjob.company.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.searchjob.company.entity.VerificationStatus;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

public interface CompanyRepository extends JpaRepository<Company, UUID> , JpaSpecificationExecutor<Company> {
    @EntityGraph(attributePaths = {"industry", "location"})
    Optional<Company> findByUserId(UUID userId);

    @Override
    @EntityGraph(attributePaths = {"industry", "location"})
    Optional<Company> findById(UUID id);

    @Override
    @EntityGraph(attributePaths = {"industry", "location"})
    Page<Company> findAll(Pageable pageable);

    boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);
    boolean existsByTaxCode(String taxCode);
    @EntityGraph(attributePaths = {"industry", "location"})
    Page<Company> findByVerificationStatus(VerificationStatus status, Pageable pageable);

    long countByIndustryId(Long industryId);
    boolean existsByIndustryId(Long industryId);
}
