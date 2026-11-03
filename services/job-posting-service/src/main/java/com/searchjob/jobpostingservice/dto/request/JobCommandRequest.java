package com.searchjob.jobpostingservice.dto.request;

import jakarta.validation.constraints.*;

public record JobCommandRequest(@NotNull @PositiveOrZero Long version, @Size(max = 500) String reason) {}
