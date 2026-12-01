package com.searchjob.company.application.dto.response;

public record LocationUsageResponse(Long locationId, boolean inUse, long companyCount) {}
