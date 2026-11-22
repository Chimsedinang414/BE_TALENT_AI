package com.searchjob.jobpostingservice.dto.request;

import com.searchjob.jobpostingservice.entity.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
public class JobSearchRequest {
    @Size(max = 200) private String keyword;
    @Positive private Long categoryId;
    @Size(max = 500) private String location;
    @Positive private Long provinceId;
    // Combined with legacy provinceId using OR; omitted/empty means no additional province filter.
    private List<@NotNull @Positive Long> provinceIds;
    @Positive private Long districtId;
    @Positive private Long wardId;
    // Combined with legacy wardId using OR; omitted/empty means no additional ward filter.
    private List<@NotNull @Positive Long> wardIds;
    @PositiveOrZero private Long salaryMin;
    @PositiveOrZero private Long salaryMax;
    @Pattern(regexp = "[A-Z]{3}") private String salaryCurrency;
    private Boolean isSalaryNegotiable;
    private ExperienceLevel experienceLevel;
    private JobType jobType;
    private WorkMode workMode;
    private UUID companyId;
    @Min(0) @Max(10000) private int page = 0;
    @Min(1) @Max(100) private int size = 20;
    @NotNull @Pattern(regexp = "(createdAt|publishedAt|salaryMin|salaryMax|deadline),(asc|desc)")
    private String sort = "publishedAt,desc";
    @AssertTrue(message = "salaryMin must not exceed salaryMax")
    public boolean isSalaryRangeValid() {
        return salaryMin == null || salaryMax == null || salaryMin <= salaryMax;
    }
    @AssertTrue(message = "salaryCurrency is required for a salary range filter")
    public boolean isSalaryCurrencyValid() {
        return (salaryMin == null && salaryMax == null) || salaryCurrency != null;
    }
}
