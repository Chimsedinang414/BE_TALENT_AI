package com.searchjob.jobpostingservice.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor

public class JobCategory {

    private Long categoryId;

    private String categoryName;

    private String description;

    // Reference owned by company-service; deliberately not a cross-database foreign key.
    private Long industryId;

    private boolean isActive = true;
}
