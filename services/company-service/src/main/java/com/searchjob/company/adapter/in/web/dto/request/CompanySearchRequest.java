package com.searchjob.company.adapter.in.web.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

@Data
public class CompanySearchRequest {
    private String name;

    private Long industryId;

    private Long locationId;

    @Min(1)
    private Integer minSize;

    @Min(1)
    private Integer maxSize;

    @Min(0)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 10;

}
