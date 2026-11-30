package com.searchjob.auth.adapter.out.persistence.repository;

import com.searchjob.auth.adapter.out.persistence.entity.AuthOutboxJpaEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuthOutboxJpaRepository extends JpaRepository<AuthOutboxJpaEntity, Long> {

    List<AuthOutboxJpaEntity> findByPublishedAtIsNullOrderByIdAsc(Pageable pageable);
}
