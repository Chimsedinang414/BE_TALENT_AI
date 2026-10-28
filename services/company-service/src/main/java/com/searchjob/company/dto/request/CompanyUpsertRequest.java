package com.searchjob.company.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.*;
import java.time.Year;

public record CompanyUpsertRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2048) @Pattern(regexp = "(?i)https?://[^\\s]+") String logoUrl,
        @Size(max = 2048) @Pattern(regexp = "(?i)https?://[^\\s]+") String coverImageUrl,
        @NotBlank String description,
        @NotBlank @Size(max = 50) String taxCode,
        @Size(max = 2048) @Pattern(regexp = "(?i)https?://[^\\s]+") String website,
        @Positive Integer companySize,
        @Min(1) Integer foundedYear,
        @Email @Size(max = 255) String contactEmail,
        @Size(max = 30) String contactPhone,
        @Size(max = 500) String address,
        @Positive Long locationId,
        @Positive Long industryId
) {
    public CompanyUpsertRequest {
        name = trim(name);
        description = trim(description);
        taxCode = trim(taxCode);
        logoUrl = optional(logoUrl);
        coverImageUrl = optional(coverImageUrl);
        website = optional(website);
        contactEmail = optional(contactEmail);
        contactPhone = optional(contactPhone);
        address = optional(address);
    }

    @JsonIgnore
    @AssertTrue(message = "Founded year cannot be in the future")
    public boolean isFoundedYearValid() {
        return foundedYear == null || foundedYear <= Year.now(java.time.ZoneOffset.UTC).getValue();
    }

    private static String trim(String value) {
        return value == null ? null : value.strip();
    }

    private static String optional(String value) {
        String trimmed = trim(value);
        return trimmed == null || trimmed.isEmpty() ? null : trimmed;
    }
}
