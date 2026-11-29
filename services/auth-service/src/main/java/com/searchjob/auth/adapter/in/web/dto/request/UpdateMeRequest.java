package com.searchjob.auth.adapter.in.web.dto.request;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UpdateMeRequest(
    @Size(min = 2, max = 100, message = "Full name must be between 2 and 100 characters")
    String fullName,

    @Size(max = 30, message = "Phone cannot exceed 30 characters")
    @Pattern(regexp = "^$|^[0-9+\\-\\s]{8,15}$", message = "Phone number format is invalid")
    String phone,

    @Size(max = 255, message = "Address cannot exceed 255 characters")
    String address
) {}
