package com.searchjob.company.application.port.out;

import com.searchjob.company.application.dto.response.*;
import java.util.*;

public interface CompanyCatalogQueries {
  List<IndustryResponse> industries();

  Optional<IndustryResponse> industry(Long id);

  List<LocationResponse> locations();
}
