package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Location;
import java.util.List;
import java.util.Optional;

public interface LocationRepository {
    Optional<Location> findById(Long id);
    List<Location> findAll(List<String> order);
}
