package com.searchjob.jobpostingservice.repository;

import com.searchjob.jobpostingservice.entity.AdministrativeLocation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AdministrativeLocationRepository extends JpaRepository<AdministrativeLocation, Long> {
    List<AdministrativeLocation> findByParentIdIsNullOrderByNameAscIdAsc();
    List<AdministrativeLocation> findByParentIdOrderByNameAscIdAsc(Long parentId);
}
