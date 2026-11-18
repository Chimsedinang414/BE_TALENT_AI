package com.searchjob.jobpostingservice.dto.request;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import jakarta.validation.constraints.*;
import com.searchjob.jobpostingservice.entity.*;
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
}
