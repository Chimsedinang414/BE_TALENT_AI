package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Location;
import java.util.Optional;

public interface LocationManagementRepository extends LocationRepository {
    Optional<Location> findByIdForUpdate(Long id);
    boolean existsByNormalizedName(String name, Long excludedId);
    long countCompanies(Long id);
    Location saveAndFlush(Location location);
    void deleteAndFlush(Location location);
}
