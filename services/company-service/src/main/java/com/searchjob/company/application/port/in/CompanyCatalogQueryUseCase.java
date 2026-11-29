package com.searchjob.company.application.port.in;

import com.searchjob.company.application.dto.response.*;
import java.util.List;

public interface CompanyCatalogQueryUseCase {
  List<IndustryResponse> listIndustries();

  IndustryResponse getIndustry(Long id);

  List<IndustryResponse> listIndustriesInCompanies();

  List<LocationResponse> listLocations();
}
