package com.searchjob.jobpostingservice.infrastructure.persistence.repository;

import com.searchjob.jobpostingservice.infrastructure.persistence.entity.SavedJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.UUID;

public interface SavedJobRepository extends JpaRepository<SavedJob, UUID>, JpaSpecificationExecutor<SavedJob> {
    @Override
    @EntityGraph(attributePaths = "jobPost")
    Page<SavedJob> findAll(Specification<SavedJob> spec, Pageable pageable);
    boolean existsByUserIdAndJobPostJobPostId(UUID userId, UUID jobPostId);
    @Modifying
    @Query(value = "INSERT INTO jobs.saved_jobs(id,user_id,job_post_id,created_at) VALUES (:id,:userId,:jobId,:now) ON CONFLICT (user_id,job_post_id) DO NOTHING", nativeQuery = true)
    int saveIfAbsent(UUID id, UUID userId, UUID jobId, Instant now);

    @Modifying
    @Query("delete from SavedJob s where s.userId=:userId and s.jobPost.jobPostId=:jobId")
    int remove(UUID userId, UUID jobId);
}
