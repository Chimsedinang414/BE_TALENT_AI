package com.searchjob.company.application.port.out;

import com.searchjob.company.domain.model.Industry;
import java.util.List;
import java.util.Optional;

public interface IndustryRepository {
    Optional<Industry> findById(Long id);
    List<Industry> findAll(List<String> order);
    Industry save(Industry industry);
    void delete(Industry industry);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
