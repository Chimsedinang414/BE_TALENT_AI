package com.searchjob.auth.adapter.in.web.dto.request;

import jakarta.validation.constraints.Size;

/** Request payload for updating or clearing the authenticated user's avatar URL. */
public record UpdateAvatarRequest(
        @Size(max = 1000, message = "Avatar URL cannot exceed 1000 characters")
        String avatarUrl
) {}
