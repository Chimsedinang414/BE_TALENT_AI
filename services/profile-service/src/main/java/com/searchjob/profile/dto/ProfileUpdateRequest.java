package com.searchjob.profile.dto;

import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;

public record ProfileUpdateRequest(
        @Size(max = 150) String fullName,
        @Email @Size(max = 320) String email,
        @Size(max = 30) String phone,
        @Size(max = 200) String headline,
        @Size(max = 5000) String summary,
        @Size(max = 200) String location,
        @Size(max = 1000) String avatarUrl,
        Boolean searchable,
        Boolean showEmail,
        Boolean showPhone) {}
