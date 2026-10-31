package com.searchjob.jobpostingservice.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record SavedJobRequest(@NotNull UUID jobPostId) {}
