package com.searchjob.jobpostingservice.application.result;

import java.util.UUID;

public record JobStatusResult(UUID jobId, String status, boolean accepting, UUID companyId, String expiresAt,
                              UUID recruiterId) {}
