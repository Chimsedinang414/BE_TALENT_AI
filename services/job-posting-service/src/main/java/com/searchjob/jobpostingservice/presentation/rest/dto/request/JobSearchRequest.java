package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import com.searchjob.jobpostingservice.domain.model.*;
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
    private Boolean hotOnly;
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

    public com.searchjob.jobpostingservice.application.command.JobSearchRequest toApplication() {
        var result = new com.searchjob.jobpostingservice.application.command.JobSearchRequest();
        result.setKeyword(getKeyword());
        result.setCategoryId(getCategoryId());
        result.setLocation(getLocation());
        result.setProvinceId(getProvinceId());
        result.setProvinceIds(getProvinceIds());
        result.setDistrictId(getDistrictId());
        result.setWardId(getWardId());
        result.setWardIds(getWardIds());
        result.setSalaryMin(getSalaryMin());
        result.setSalaryMax(getSalaryMax());
        result.setSalaryCurrency(getSalaryCurrency());
        result.setIsSalaryNegotiable(getIsSalaryNegotiable());
        result.setExperienceLevel(getExperienceLevel());
        result.setJobType(getJobType());
        result.setWorkMode(getWorkMode());
        result.setCompanyId(getCompanyId());
        result.setHotOnly(getHotOnly());
        result.setPage(getPage());
        result.setSize(getSize());
        result.setSort(getSort());
        return result;
    }
}
