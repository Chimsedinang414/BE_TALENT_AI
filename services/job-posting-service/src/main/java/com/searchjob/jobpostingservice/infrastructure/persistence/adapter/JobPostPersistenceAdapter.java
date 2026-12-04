package com.searchjob.jobpostingservice.infrastructure.persistence.adapter;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.JobSearchRequest;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.infrastructure.persistence.repository.*;
import com.searchjob.jobpostingservice.infrastructure.persistence.PageMapping;
import com.searchjob.jobpostingservice.infrastructure.persistence.mapper.JobPersistenceMapper;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import java.util.*;
import java.time.Instant;

@Component
public class JobPostPersistenceAdapter implements com.searchjob.jobpostingservice.application.port.JobCommandStore {
    private final JobPostRepository repository;
    private final EntityManager em;
    public JobPostPersistenceAdapter(JobPostRepository repository, EntityManager em) { this.repository = repository; this.em = em; }
    public boolean existsByCategory_CategoryId(Long id) { return repository.existsByCategory_CategoryId(id); }
    public Optional<JobPost> findById(UUID id) { return repository.findById(id).map(JobPersistenceMapper::toDomain); }
    public Optional<JobPost> findByJobPostIdAndCompanyId(UUID id, UUID companyId) {
        return repository.findByJobPostIdAndCompanyId(id, companyId).map(JobPersistenceMapper::toDomain);
    }
    public Optional<JobPost> findVisible(UUID id, Instant now) {
        return repository.findOne(JobSpecifications.visible(now).and((root, query, cb) -> cb.equal(root.get("jobPostId"), id)))
                .map(JobPersistenceMapper::toDomain);
    }
    public boolean isVisible(UUID id, Instant now) {
        return repository.exists(JobSpecifications.visible(now).and((root, query, cb) -> cb.equal(root.get("jobPostId"), id)));
    }
    public PageResponse<com.searchjob.jobpostingservice.application.result.JobSummaryResponse> search(JobSearchRequest filter, Instant now) {
        var page = repository.findAll(JobSpecifications.visible(now).and(JobSpecifications.hot(filter, now)).and(JobSpecifications.filters(filter)), pageable(filter));
        return PageMapping.from(page.map(entity -> com.searchjob.jobpostingservice.application.result.JobSummaryResponse.from(
                JobPersistenceMapper.toSummaryDomain(entity))));
    }
    public PageResponse<JobPost> listOwn(UUID companyId, PostStatus status, JobSearchRequest filter, Instant now) {
        Specification<com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost> owned = (root, query, cb) -> cb.and(cb.equal(root.get("companyId"), companyId), cb.isFalse(root.get("isDeleted")));
        return page(repository.findAll(owned.and(JobSpecifications.status(status, now)).and(JobSpecifications.filters(filter)), pageable(filter)));
    }
    private PageResponse<JobPost> page(Page<com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost> page) {
        if (!page.isEmpty()) repository.fetchDetailsByIds(page.map(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost::getJobPostId).getContent());
        return PageMapping.from(page.map(JobPersistenceMapper::toDomain));
    }
    private static Pageable pageable(JobSearchRequest filter) {
        String[] parts = filter.getSort().split(",");
        return PageRequest.of(filter.getPage(), filter.getSize(), Sort.by(Sort.Direction.fromString(parts[1]), parts[0]).and(Sort.by("jobPostId")));
    }
    public JobPost saveAndFlush(JobPost source) {
        var target = source.getJobPostId() == null ? new com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost()
                : repository.findById(source.getJobPostId()).orElseThrow();
        if (source.getJobPostId() != null && !Objects.equals(target.getVersion(), source.getVersion()))
            throw new org.springframework.orm.ObjectOptimisticLockingFailureException(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost.class, source.getJobPostId());
        target.setCompanyId(source.getCompanyId());
        target.setTitle(source.getTitle());
        target.setDescription(source.getDescription());
        target.setRequirements(source.getRequirements());
        target.setBenefits(source.getBenefits());
        target.setSalaryMin(source.getSalaryMin());
        target.setSalaryMax(source.getSalaryMax());
        target.setSalaryCurrency(source.getSalaryCurrency());
        target.setJobType(source.getJobType());
        target.setIsSalaryNegotiable(source.getIsSalaryNegotiable());
        target.setLocation(source.getLocation());
        target.setExperienceLevel(source.getExperienceLevel());
        target.setWorkMode(source.getWorkMode());
        target.setHeadCount(source.getHeadCount());
        target.setDeadline(source.getDeadline());
        target.setStatus(source.getStatus());
        target.setViewCount(source.getViewCount());
        target.setApplicationCount(source.getApplicationCount());
        target.setPublishedAt(source.getPublishedAt());
        target.setUpdatedAt(source.getUpdatedAt());
        target.setDeleted(source.isDeleted());
        target.setDeletedAt(source.getDeletedAt());
        target.setDeletedBy(source.getDeletedBy());
        target.setDeleteReason(source.getDeleteReason());
        target.setClosedAt(source.getClosedAt());
        target.setCloseReason(source.getCloseReason());
        target.setReviewedBy(source.getReviewedBy());
        target.setReviewedAt(source.getReviewedAt());
        target.setModerationNote(source.getModerationNote());
        target.setHiddenAt(source.getHiddenAt());
        target.setHiddenBy(source.getHiddenBy());
        target.setHiddenReason(source.getHiddenReason());
        target.setCreatedBy(source.getCreatedBy());
        target.setCategory(source.getCategory() == null ? null : em.getReference(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory.class, source.getCategory().getCategoryId()));
        Set<Long> desired = new HashSet<>();
        source.getSkills().forEach(link -> desired.add(link.getSkill().getSkillId()));
        // Retain existing links: removing and reinserting the same composite key breaks a single flush.
        target.getSkills().removeIf(link -> !desired.contains(link.getSkill().getSkillId()));
        Set<Long> retained = new HashSet<>();
        target.getSkills().forEach(link -> retained.add(link.getSkill().getSkillId()));
        source.getSkills().stream().map(link -> link.getSkill().getSkillId()).filter(id -> !retained.contains(id))
                .forEach(id -> target.addSkill(em.getReference(com.searchjob.jobpostingservice.infrastructure.persistence.entity.Skill.class, id)));
        target.getLocations().clear();
        source.getLocations().forEach(location -> target.getLocations().add(new com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobLocation(location.getProvinceId(), location.getWardId(), location.getAddressLine())));
        return JobPersistenceMapper.toDomain(repository.saveAndFlush(target));
    }
}
