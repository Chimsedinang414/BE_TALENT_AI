package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.*;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class JobPostCreationRequest {
    @Size(max = 200)
    private String title;
    @Size(max = 50000)
    private String description;
    @Size(max = 50000)
    private String requirements;
    @Size(max = 50000)
    private String benefits;
    @Positive
    private Long categoryId;
    @NotNull
    @Size(max = 100)
    private List<@NotNull @Positive Long> skillIds = List.of();
    @PositiveOrZero
    private Long salaryMin;
    @PositiveOrZero
    private Long salaryMax;
    @NotNull
    @Pattern(regexp = "[A-Z]{3}")
    private String salaryCurrency = "VND";
    @NotNull
    private Boolean isSalaryNegotiable = false;
    @Size(max = 500)
    private String location;

    // Omitted/null preserves structured locations on updates; [] explicitly clears them.
    @Size(max = 20)
    private List<@jakarta.validation.Valid @NotNull JobLocationRequest> locations;
    private ExperienceLevel experienceLevel;
    private JobType jobType;
    private WorkMode workMode;
    @Positive
    private Integer headCount;
    @Future
    private Instant deadline;

    @AssertTrue(message = "salaryMin must not exceed salaryMax")
    public boolean isSalaryRangeValid() {
        return salaryMin == null || salaryMax == null || salaryMin <= salaryMax;
    }

    @AssertTrue(message = "skillIds must not contain duplicate IDs")
    public boolean isSkillSelectionUnique() {
        return skillIds == null || skillIds.stream().distinct().count() == skillIds.size();
    }

    public com.searchjob.jobpostingservice.application.command.JobPostCreationRequest toApplication() {
        var result = new com.searchjob.jobpostingservice.application.command.JobPostCreationRequest();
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
        return result;
    }
}
