package com.searchjob.jobpostingservice.infrastructure.persistence.mapper;

import com.searchjob.jobpostingservice.domain.model.*;

public final class JobPersistenceMapper {
    private JobPersistenceMapper() {}
    public static JobPost toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost source) {
        return toDomain(source, true);
    }
    /** List projections need locations and the category ID, without loading skills or category details. */
    public static JobPost toSummaryDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost source) {
        return toDomain(source, false);
    }
    private static JobPost toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobPost source, boolean details) {
        if (source == null) return null;
        var result = new JobPost();
        result.setJobPostId(source.getJobPostId());
        result.setCompanyId(source.getCompanyId());
        result.setHot(source.isHot());
        result.setHotStartedAt(source.getHotStartedAt());
        result.setHotUntil(source.getHotUntil());
        result.setHotGrantId(source.getHotGrantId());
        result.setHotSubscriptionId(source.getHotSubscriptionId());
        result.setTitle(source.getTitle());
        result.setDescription(source.getDescription());
        result.setRequirements(source.getRequirements());
        result.setBenefits(source.getBenefits());
        result.setSalaryMin(source.getSalaryMin());
        result.setSalaryMax(source.getSalaryMax());
        result.setSalaryCurrency(source.getSalaryCurrency());
        result.setJobType(source.getJobType());
        result.setIsSalaryNegotiable(source.getIsSalaryNegotiable());
        result.setLocation(source.getLocation());
        result.setExperienceLevel(source.getExperienceLevel());
        result.setWorkMode(source.getWorkMode());
        result.setHeadCount(source.getHeadCount());
        result.setDeadline(source.getDeadline());
        result.setStatus(source.getStatus());
        result.setViewCount(source.getViewCount());
        result.setApplicationCount(source.getApplicationCount());
        result.setPublishedAt(source.getPublishedAt());
        result.setCreatedAt(source.getCreatedAt());
        result.setUpdatedAt(source.getUpdatedAt());
        result.setDeleted(source.isDeleted());
        result.setDeletedAt(source.getDeletedAt());
        result.setDeletedBy(source.getDeletedBy());
        result.setDeleteReason(source.getDeleteReason());
        result.setClosedAt(source.getClosedAt());
        result.setCloseReason(source.getCloseReason());
        result.setReviewedBy(source.getReviewedBy());
        result.setReviewedAt(source.getReviewedAt());
        result.setModerationNote(source.getModerationNote());
        result.setHiddenAt(source.getHiddenAt());
        result.setHiddenBy(source.getHiddenBy());
        result.setHiddenReason(source.getHiddenReason());
        result.setCreatedBy(source.getCreatedBy());
        result.setVersion(source.getVersion());
        if (details) result.setCategory(toDomain(source.getCategory()));
        else if (source.getCategory() != null) {
            var category = new JobCategory();
            category.setCategoryId(source.getCategory().getCategoryId());
            result.setCategory(category);
        }
        result.setLocations(source.getLocations().stream().map(JobPersistenceMapper::toDomain).collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new)));
        if (details) result.setSkills(source.getSkills().stream().map(link -> {
            var value = new JobRequirementSkill();
            value.setJobPost(result);
            value.setSkill(toDomain(link.getSkill()));
            value.setId(new JobRequirementSkillId(source.getJobPostId(), link.getSkill().getSkillId()));
            return value;
        }).collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new)));
        return result;
    }
    public static JobCategory toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobCategory source) {
        if (source == null) return null;
        var result = new JobCategory();
        result.setCategoryId(source.getCategoryId());
        result.setCategoryName(source.getCategoryName());
        result.setDescription(source.getDescription());
        result.setIndustryId(source.getIndustryId());
        result.setActive(source.isActive());
        return result;
    }
    public static Skill toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.Skill source) {
        if (source == null) return null;
        var result = new Skill();
        result.setSkillId(source.getSkillId());
        result.setSkillName(source.getSkillName());
        return result;
    }
    public static JobLocation toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.JobLocation source) {
        if (source == null) return null;
        var result = new JobLocation();
        result.setProvinceId(source.getProvinceId());
        result.setWardId(source.getWardId());
        result.setAddressLine(source.getAddressLine());
        return result;
    }
    public static AdministrativeLocation toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.AdministrativeLocation source) {
        if (source == null) return null;
        var result = new AdministrativeLocation();
        result.setId(source.getId());
        result.setCode(source.getCode());
        result.setName(source.getName());
        result.setType(AdministrativeLocation.Type.valueOf(source.getType().name()));
        result.setParentId(source.getParentId());
        return result;
    }
    public static SavedJob toDomain(com.searchjob.jobpostingservice.infrastructure.persistence.entity.SavedJob source) {
        if (source == null) return null;
        var result = new SavedJob();
        result.setId(source.getId());
        result.setUserId(source.getUserId());
        result.setCreatedAt(source.getCreatedAt());
        result.setJobPost(toSummaryDomain(source.getJobPost()));
        return result;
    }
}
