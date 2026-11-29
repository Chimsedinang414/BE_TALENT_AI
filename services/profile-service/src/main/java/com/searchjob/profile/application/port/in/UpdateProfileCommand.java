package com.searchjob.profile.application.port.in;

import java.time.Instant;
import java.util.List;

/** Input command carrying selective updates for a candidate profile and preferences. */
public record UpdateProfileCommand(
        String fullName,
        String email,
        String phone,
        String headline,
        String summary,
        String location,
        String avatarUrl,
        Instant dob,
        String gender,
        String address,
        String desiredJobTitle,
        Long minDesiredSalary,
        Long maxDesiredSalary,
        String currency,
        String desiredLocation,
        Integer yearsOfExperience,
        String jobSearchStatus,
        Boolean searchable,
        Boolean showEmail,
        Boolean showPhone,
        List<String> desiredIndustries,
        String experienceLevel,
        Boolean salaryNegotiable,
        List<String> desiredLocations,
        List<String> currentSeniorityLevels,
        List<String> employmentTypes,
        String workMode,
        WorkPreferencesInput workPreferences
) {
    /** Nested command for desired workplace benefits. */
    public record WorkPreferencesInput(
            Boolean hybrid,
            Boolean thirteenthMonthSalary,
            Boolean healthInsurance
    ) {}
}
