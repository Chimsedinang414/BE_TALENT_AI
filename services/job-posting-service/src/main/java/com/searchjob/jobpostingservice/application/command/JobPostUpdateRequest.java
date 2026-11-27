package com.searchjob.jobpostingservice.application.command;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class JobPostUpdateRequest extends JobPostCreationRequest {
    private Long version;
}
