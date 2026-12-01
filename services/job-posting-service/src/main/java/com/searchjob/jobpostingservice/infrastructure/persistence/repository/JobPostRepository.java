package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

import java.util.UUID;

public interface JobPostRepository extends JpaRepository<JobPost, UUID>, JpaSpecificationExecutor<JobPost> {
    boolean existsByCategory_CategoryId(Long categoryId);
    @EntityGraph(attributePaths = {"category", "skills", "skills.skill"})
    Optional<JobPost> findByJobPostIdAndCompanyId(UUID jobPostId, UUID companyId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM JobPost j WHERE j.jobPostId = :id")
    Optional<JobPost> findByIdForUpdate(@Param("id") UUID id);

    @Query("select distinct j from JobPost j left join fetch j.category left join fetch j.skills s left join fetch s.skill where j.jobPostId in :ids")
    List<JobPost> fetchDetailsByIds(List<UUID> ids);
}
