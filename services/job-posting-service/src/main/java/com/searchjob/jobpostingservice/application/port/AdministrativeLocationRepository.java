package com.searchjob.jobpostingservice.application.port;

import com.searchjob.jobpostingservice.domain.model.*;
import com.searchjob.jobpostingservice.application.command.*;
import java.util.*;

public interface AdministrativeLocationRepository {
    boolean existsById(Long id);
    Optional<AdministrativeLocation> findById(Long id);
    List<AdministrativeLocation> findByParentIdIsNullOrderByNameAscIdAsc();
    List<AdministrativeLocation> findByParentIdOrderByNameAscIdAsc(Long id);
}
