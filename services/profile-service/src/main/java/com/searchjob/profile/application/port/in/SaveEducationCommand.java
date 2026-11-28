package com.searchjob.profile.application.port.in;

import java.time.Instant;

/** Input command for creating or updating an education record. */
public record SaveEducationCommand(
        String school,
        String degree,
        String fieldOfStudy,
        String description,
        Instant startDate,
        Instant endDate,
        boolean isStudying
) {}
