package com.searchjob.company.application.dto.response;

import java.util.UUID;

public record CompanySearchResponse (
    UUID id,
    String name,
    String logoUrl,
    String description,
    String website,
    Integer companySize,
    String address,
    Long industryId,
    Long locationId
){
}
