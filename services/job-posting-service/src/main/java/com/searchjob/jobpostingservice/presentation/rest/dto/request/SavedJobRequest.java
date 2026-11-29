package com.searchjob.jobpostingservice.presentation.rest.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record SavedJobRequest(@NotNull UUID jobPostId) {
    public com.searchjob.jobpostingservice.application.command.SavedJobRequest toApplication() {
        return new com.searchjob.jobpostingservice.application.command.SavedJobRequest(jobPostId());
    }
}
