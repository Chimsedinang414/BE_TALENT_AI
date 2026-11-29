package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Sort;
import java.util.List;
import org.springframework.stereotype.Repository;

@Repository
public interface JobCategoryRepository extends JpaRepository<JobCategory, Long>, JpaSpecificationExecutor<JobCategory> {
    List<JobCategory> findByIsActiveTrue(Sort sort);
    boolean existsByCategoryNameIgnoreCase(String name);
    boolean existsByCategoryNameIgnoreCaseAndCategoryIdNot(String name, Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update JobCategory c set c.industryId = null where c.industryId = :industryId")
    int detachIndustry(Long industryId);
}
