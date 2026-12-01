package com.searchjob.company.adapter.out.persistence.repository;

import com.searchjob.company.adapter.out.persistence.entity.Company;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CompanyRepository extends JpaRepository<Company, UUID> , JpaSpecificationExecutor<Company> {
    @EntityGraph(attributePaths = {"industry", "location"})
    Optional<Company> findByUserId(UUID userId);

    @Override
    @EntityGraph(attributePaths = {"industry", "location"})
    Optional<Company> findById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Company c WHERE c.id = :id")
    Optional<Company> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT c.id FROM Company c WHERE c.userId = :userId")
    List<UUID> findIdsByUserId(@Param("userId") UUID userId);

    @Override
    @EntityGraph(attributePaths = {"industry", "location"})
    Page<Company> findAll(Specification<Company> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"industry", "location"})
    Page<Company> findAll(Pageable pageable);

    boolean existsByTaxCodeAndIdNot(String taxCode, UUID id);
    boolean existsByTaxCode(String taxCode);
    @EntityGraph(attributePaths = {"industry", "location"})
    Page<Company> findByVerificationStatus(VerificationStatus status, Pageable pageable);

    long countByIndustryId(Long industryId);
    interface IndustryUsage {
        Long getIndustryId();
        Long getCompanyCount();
    }

    @Query("select c.industry.id as industryId, count(c.id) as companyCount from Company c where c.industry is not null group by c.industry.id")
    List<IndustryUsage> countCompaniesByIndustry();

    boolean existsByIndustryId(Long industryId);
}
