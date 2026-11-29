package com.searchjob.profile.application.port.in;

import java.time.Instant;

/** Input command for creating or updating a work experience record. */
public record SaveExperienceCommand(
        String company,
        String title,
        String location,
        String description,
        Instant startDate,
        Instant endDate,
        boolean current
) {}
