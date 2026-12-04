package com.searchjob.jobpostingservice.application.command;

import com.searchjob.jobpostingservice.domain.model.*;
import lombok.Getter;
import lombok.Setter;
import java.util.List;
import java.util.UUID;

@Getter
@Setter
public class JobSearchRequest {
    private String keyword;
    private Long categoryId;
    private String location;
    private Long provinceId;
    // Combined with legacy provinceId using OR; omitted/empty means no additional province filter.
    private List<Long> provinceIds;
    private Long districtId;
    private Long wardId;
    // Combined with legacy wardId using OR; omitted/empty means no additional ward filter.
    private List<Long> wardIds;
    private Long salaryMin;
    private Long salaryMax;
    private String salaryCurrency;
    private Boolean isSalaryNegotiable;
    private ExperienceLevel experienceLevel;
    private JobType jobType;
    private WorkMode workMode;
    private UUID companyId;
    private Boolean hotOnly;
    private int page = 0;
    private int size = 20;
    private String sort = "publishedAt,desc";
    public boolean isSalaryRangeValid() {
        return salaryMin == null || salaryMax == null || salaryMin <= salaryMax;
    }
    public boolean isSalaryCurrencyValid() {
        return (salaryMin == null && salaryMax == null) || salaryCurrency != null;
    }
}
