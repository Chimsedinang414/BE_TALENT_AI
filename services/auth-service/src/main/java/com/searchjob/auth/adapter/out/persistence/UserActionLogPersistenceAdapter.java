package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.entity.UserActionLogJpaEntity;
import com.searchjob.auth.adapter.out.persistence.repository.UserActionLogJpaRepository;
import com.searchjob.auth.application.port.out.UserActionLogPersistencePort;
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.UserActionLog;
import com.searchjob.auth.domain.model.UserActionType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/** JPA adapter implementing {@link UserActionLogPersistencePort}. */
@Component
public class UserActionLogPersistenceAdapter implements UserActionLogPersistencePort {

    private final UserActionLogJpaRepository repository;

    public UserActionLogPersistenceAdapter(UserActionLogJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserActionLog save(UserActionLog log) {
        UserActionLogJpaEntity entity = toEntity(log);
        return toDomain(repository.save(entity));
    }

    @Override
    public PagedResult<UserActionLog> findByUserId(UUID userId, UserActionType action, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<UserActionLogJpaEntity> result = action == null
                ? repository.findByUserId(userId, pageable)
                : repository.findByUserIdAndAction(userId, action, pageable);
        List<UserActionLog> items = result.getContent().stream().map(this::toDomain).toList();
        return new PagedResult<>(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private UserActionLogJpaEntity toEntity(UserActionLog domain) {
        UserActionLogJpaEntity entity = new UserActionLogJpaEntity();
        entity.setId(domain.getId());
        entity.setUserId(domain.getUserId());
        entity.setActorId(domain.getActorId());
        entity.setActorEmail(domain.getActorEmail());
        entity.setActorDisplayName(domain.getActorDisplayName());
        entity.setAction(domain.getAction());
        entity.setReason(domain.getReason());
        entity.setOldValue(domain.getOldValue());
        entity.setNewValue(domain.getNewValue());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    private UserActionLog toDomain(UserActionLogJpaEntity entity) {
        return new UserActionLog(
                entity.getId(),
                entity.getUserId(),
                entity.getActorId(),
                entity.getActorEmail(),
                entity.getActorDisplayName(),
                entity.getAction(),
                entity.getReason(),
                entity.getOldValue(),
                entity.getNewValue(),
                entity.getCreatedAt()
        );
    }
}
