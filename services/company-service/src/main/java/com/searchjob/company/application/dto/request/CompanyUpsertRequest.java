package com.searchjob.company.application.dto.request;

import java.time.Year;

public record CompanyUpsertRequest(
          String name,
         String description,
          String taxCode,
          String website,
         Integer companySize,
         Integer foundedYear,
          String contactEmail,
         String contactPhone,
         String address,
         Long locationId,
         Long industryId
) {
    public CompanyUpsertRequest {
        name = trim(name);
        description = trim(description);
        taxCode = trim(taxCode);
        website = optional(website);
        contactEmail = optional(contactEmail);
        contactPhone = optional(contactPhone);
        address = optional(address);
    }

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
