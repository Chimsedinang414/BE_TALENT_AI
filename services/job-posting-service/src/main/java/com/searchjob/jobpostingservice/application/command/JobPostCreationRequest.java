package com.searchjob.jobpostingservice.application.command;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import com.searchjob.jobpostingservice.domain.model.*;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
public class JobPostCreationRequest {
    private String title;
    private String description;
    private String requirements;
    private String benefits;
    private Long categoryId;
    private List<Long> skillIds = List.of();
    private Long salaryMin;
    private Long salaryMax;
    private String salaryCurrency = "VND";
    private Boolean isSalaryNegotiable = false;
    private String location;

    // Omitted/null preserves structured locations on updates; [] explicitly clears them.
    private List<JobLocationRequest> locations;
    private ExperienceLevel experienceLevel;
    private JobType jobType;
    private WorkMode workMode;
    private Integer headCount;
    private Instant deadline;

    public boolean isSalaryRangeValid() {
        return salaryMin == null || salaryMax == null || salaryMin <= salaryMax;
    }

    public boolean isSkillSelectionUnique() {
        return skillIds == null || skillIds.stream().distinct().count() == skillIds.size();
    }
}
