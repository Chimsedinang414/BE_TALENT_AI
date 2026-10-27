package com.searchjob.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record ExperienceRequest(@NotBlank @Size(max = 200) String company,
        @NotBlank @Size(max = 200) String title, @Size(max = 200) String location,
        @Size(max = 4000) String description, Instant startDate, Instant endDate, boolean current) {}
