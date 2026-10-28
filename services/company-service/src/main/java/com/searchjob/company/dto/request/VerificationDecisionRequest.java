package com.searchjob.company.dto.request;

import com.searchjob.company.entity.VerificationStatus;
import jakarta.validation.constraints.NotNull;

public record VerificationDecisionRequest(@NotNull VerificationStatus status) {}
