package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.adapter.out.persistence.entity.RoleJpaEntity;
import com.searchjob.auth.adapter.out.persistence.entity.UserJpaEntity;
import com.searchjob.auth.adapter.out.persistence.mapper.AuthPersistenceMapper;
import com.searchjob.auth.adapter.out.persistence.repository.UserJpaRepository;
import com.searchjob.auth.application.port.out.UserPersistencePort;
import com.searchjob.auth.domain.model.PagedResult;
import com.searchjob.auth.domain.model.RoleName;
import com.searchjob.auth.domain.model.User;
import com.searchjob.auth.domain.model.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.hibernate.Session;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.sql.DatabaseMetaData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** JPA adapter implementing {@link UserPersistencePort}. */
@Component
public class UserPersistenceAdapter implements UserPersistencePort {

    private final UserJpaRepository repository;
    private final AuthPersistenceMapper mapper;
    private final EntityManager entityManager;

    public UserPersistenceAdapter(
            UserJpaRepository repository,
            AuthPersistenceMapper mapper,
            EntityManager entityManager) {
        this.repository = repository;
        this.mapper = mapper;
        this.entityManager = entityManager;
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return repository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    public boolean existsByEmail(String email) {
        return repository.existsByEmail(email);
    }

    @Override
    public Optional<User> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id).map(mapper::toDomain);
    }

    @Override
    public User save(User user) {
        return mapper.toDomain(repository.save(mapper.toEntity(user)));
    }

    @Override
    public PagedResult<User> searchUsers(
            String q,
            RoleName role,
            UserStatus status,
            Boolean locked,
            int page,
            int size,
            String sortField,
            boolean ascending) {
        Sort sort = Sort.by(ascending ? Sort.Direction.ASC : Sort.Direction.DESC, sortField);
        PageRequest pageable = PageRequest.of(page, size, sort);
        Specification<UserJpaEntity> spec = buildSearchSpec(q, role, status, locked);
        Page<UserJpaEntity> result = repository.findAll(spec, pageable);
        List<User> items = result.getContent().stream().map(mapper::toDomain).toList();
        return new PagedResult<>(items, result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Override
    public long countActiveAdminsExcluding(UUID excludedUserId) {
        return repository.countActiveAdminsExcluding(excludedUserId, RoleName.ADMIN, UserStatus.ACTIVE);
    }

    @Override
    public void acquireAdminSetAdvisoryLock() {
        if (!isPostgreSql()) {
            return;
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext('auth.admin-set'))")
                .getSingleResult();
    }

    private boolean isPostgreSql() {
        try {
            Session session = entityManager.unwrap(Session.class);
            return Boolean.TRUE.equals(session.doReturningWork(connection -> {
                DatabaseMetaData meta = connection.getMetaData();
                return meta != null && meta.getDatabaseProductName() != null
                        && meta.getDatabaseProductName().toLowerCase().contains("postgresql");
            }));
        } catch (Exception ex) {
            return false;
        }
    }

    private static Specification<UserJpaEntity> buildSearchSpec(
            String q,
            RoleName role,
            UserStatus status,
            Boolean locked) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (q != null && !q.isBlank()) {
                String pattern = "%" + escapeLikePattern(q.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern, '\\'),
                        cb.like(cb.lower(root.get("displayName")), pattern, '\\')
                ));
            }

            if (role != null) {
                query.distinct(true);
                Join<UserJpaEntity, RoleJpaEntity> roleJoin = root.join("roles", JoinType.INNER);
                predicates.add(cb.equal(roleJoin.get("name"), role));
            }

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }

            if (Boolean.TRUE.equals(locked)) {
                predicates.add(cb.isNotNull(root.get("lockedAt")));
            } else if (Boolean.FALSE.equals(locked)) {
                predicates.add(cb.isNull(root.get("lockedAt")));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String escapeLikePattern(String input) {
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
