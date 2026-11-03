package com.searchjob.jobpostingservice.dto.request;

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
}
