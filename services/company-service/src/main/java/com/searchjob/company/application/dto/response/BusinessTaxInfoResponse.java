package com.searchjob.company.application.dto.response;

import java.util.List;

public record BusinessTaxInfoResponse(

        String taxCode,

        String name,

        String internationalName,

        String shortName,

        String address,

        String taxDepartment,

        String status,

        boolean isActive,

        boolean isBranch,

        String representative,

        String foundedDate,

        TaxIndustryInfo mainIndustry,

        List<TaxIndustryInfo> industries
) {}
