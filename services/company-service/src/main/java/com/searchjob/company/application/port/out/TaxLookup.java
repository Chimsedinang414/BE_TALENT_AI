package com.searchjob.company.application.port.out;

import com.searchjob.company.application.dto.response.BusinessTaxInfoResponse;
import com.searchjob.company.application.dto.response.HouseholdBusinessResponse;
import com.searchjob.company.application.dto.response.TaxIndustryInfo;
import java.util.List;

public interface TaxLookup {
    BusinessTaxInfoResponse lookupBusiness(String rawTaxCode);
    List<TaxIndustryInfo> lookupBusinessIndustries(String rawTaxCode);
    HouseholdBusinessResponse lookupHouseholdBusiness(String rawCode);
}
