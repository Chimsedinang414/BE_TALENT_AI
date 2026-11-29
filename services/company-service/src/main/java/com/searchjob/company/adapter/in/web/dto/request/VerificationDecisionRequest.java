package com.searchjob.company.adapter.in.web.dto.request;

import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.validation.constraints.NotNull;

public record VerificationDecisionRequest(@NotNull VerificationStatus status) {}
