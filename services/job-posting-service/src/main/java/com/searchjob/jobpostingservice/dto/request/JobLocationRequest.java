package com.searchjob.jobpostingservice.dto.request;

import jakarta.validation.constraints.*;

public record JobLocationRequest(@NotNull @Positive Long provinceId,
        @Positive Long districtId, @Positive Long wardId, @Size(max = 500) String addressLine) {}
