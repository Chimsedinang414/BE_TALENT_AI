package com.searchjob.company.application.dto.request;

import com.searchjob.company.domain.model.DocumentVerificationStatus;

public record DocumentDecisionRequest(

        DocumentVerificationStatus status,

        String rejectionReason
) {}
