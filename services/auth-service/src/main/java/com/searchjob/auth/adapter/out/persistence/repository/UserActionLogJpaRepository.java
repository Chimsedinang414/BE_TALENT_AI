package com.searchjob.auth.adapter.out.persistence.repository;

import com.searchjob.auth.adapter.out.persistence.entity.UserActionLogJpaEntity;
import com.searchjob.auth.domain.model.UserActionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface UserActionLogJpaRepository extends JpaRepository<UserActionLogJpaEntity, UUID> {

    Page<UserActionLogJpaEntity> findByUserId(UUID userId, Pageable pageable);

    Page<UserActionLogJpaEntity> findByUserIdAndAction(UUID userId, UserActionType action, Pageable pageable);
}
