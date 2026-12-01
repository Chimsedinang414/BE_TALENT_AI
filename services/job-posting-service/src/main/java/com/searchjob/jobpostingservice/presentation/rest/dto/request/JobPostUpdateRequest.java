package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class JobPostUpdateRequest extends JobPostCreationRequest {
    @NotNull
    @PositiveOrZero
    private Long version;

    public com.searchjob.jobpostingservice.application.command.JobPostUpdateRequest toApplication() {
        var result = new com.searchjob.jobpostingservice.application.command.JobPostUpdateRequest();
        result.setTitle(getTitle());
        result.setDescription(getDescription());
        result.setRequirements(getRequirements());
        result.setBenefits(getBenefits());
        result.setCategoryId(getCategoryId());
        result.setSkillIds(getSkillIds());
        result.setSalaryMin(getSalaryMin());
        result.setSalaryMax(getSalaryMax());
        result.setSalaryCurrency(getSalaryCurrency());
        result.setIsSalaryNegotiable(getIsSalaryNegotiable());
        result.setLocation(getLocation());
        result.setLocations(getLocations() == null ? null : getLocations().stream().map(JobLocationRequest::toApplication).toList());
        result.setExperienceLevel(getExperienceLevel());
        result.setJobType(getJobType());
        result.setWorkMode(getWorkMode());
        result.setHeadCount(getHeadCount());
        result.setDeadline(getDeadline());
        result.setVersion(getVersion());
        return result;
    }
}
