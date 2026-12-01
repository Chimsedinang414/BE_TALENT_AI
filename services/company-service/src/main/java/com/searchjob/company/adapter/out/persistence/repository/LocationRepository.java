package com.searchjob.company.adapter.out.persistence.repository;

import com.searchjob.company.adapter.out.persistence.entity.Location;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LocationRepository extends JpaRepository<Location, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM Location l WHERE l.id = :id")
    Optional<Location> findByIdForUpdate(@Param("id") Long id);

    @Query("SELECT (count(l) > 0) FROM Location l WHERE lower(trim(l.name)) = lower(trim(:name)) "
            + "AND (:excludedId IS NULL OR l.id <> :excludedId)")
    boolean existsByNormalizedName(@Param("name") String name, @Param("excludedId") Long excludedId);
}
