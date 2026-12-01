package com.searchjob.company.application.dto.response;

import com.searchjob.company.domain.model.Company;

public final class CompanyResponseMapper {
  private CompanyResponseMapper() {}

  public static CompanyResponse from(Company c, long industryCompanyCount) {
    var l = c.getLocation();
    var i = c.getIndustry();
    return new CompanyResponse(
        c.getId(),
        c.getName(),
        c.getVerificationStatus(),
        c.getStatus(),
        c.getSuspendedAt(),
        c.getLogoUrl(),
        c.getCoverImageUrl(),
        c.getDescription(),
        c.getTaxCode(),
        c.getWebsite(),
        c.getCompanySize(),
        c.getFoundedYear(),
        c.getContactEmail(),
        c.getContactPhone(),
        c.getAddress(),
        l == null ? null : new LocationResponse(l.getId(), l.getName(), l.getRegion()),
        i == null
            ? null
            : new IndustryResponse(
                i.getId(), i.getName(), i.getDescription(), industryCompanyCount),
        c.getCreatedAt(),
        c.getUpdatedAt(),
        c.getVersion());
  }
}
