package com.searchjob.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record EducationRequest(@NotBlank @Size(max = 200) String school,
        @Size(max = 150) String degree, @Size(max = 150) String fieldOfStudy,
        @Size(max = 2000) String description, Instant startDate, Instant endDate) {}
