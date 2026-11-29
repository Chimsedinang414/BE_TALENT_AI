package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.IdempotencyKeyJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.IdempotencyKeyJpaRepository;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.domain.model.IdempotencyRecord;
import jakarta.persistence.EntityExistsException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/** Outbound persistence adapter bridging {@link IdempotencyPersistencePort} to Spring Data JPA. */
@Component
public class IdempotencyPersistenceAdapter implements IdempotencyPersistencePort {

    private final IdempotencyKeyJpaRepository jpaRepository;
    private final PaymentPersistenceMapper mapper;

    @PersistenceContext
    private EntityManager entityManager;

    public IdempotencyPersistenceAdapter(IdempotencyKeyJpaRepository jpaRepository, PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<IdempotencyRecord> findByKeyAndExpiresAtAfter(String key, Instant now) {
        return jpaRepository.findByKeyAndExpiresAtAfter(key, now).map(mapper::toDomain);
    }

    @Override
    public IdempotencyRecord saveIdempotencyKey(IdempotencyRecord record) {
        IdempotencyKeyJpaEntity saved = jpaRepository.save(mapper.toEntity(record));
        return mapper.toDomain(saved);
    }

    @Override
    public void deleteByExpiresAtBefore(Instant now) {
        jpaRepository.deleteByExpiresAtBefore(now);
    }

    @Override
    public int purgeExpiredKeys(Instant now) {
        return jpaRepository.deleteByExpiresAtBefore(now);
    }

    @Override
    public boolean tryClaimKey(IdempotencyRecord placeholder) {
        jpaRepository.deleteIfExpired(placeholder.getKey(), Instant.now());
        try {
            IdempotencyKeyJpaEntity entity = mapper.toEntity(placeholder);
            if (entityManager != null) {
                entityManager.persist(entity);
                entityManager.flush();
            } else {
                jpaRepository.saveAndFlush(entity);
            }
            return true;
        } catch (EntityExistsException | DataIntegrityViolationException ex) {
            return false;
        } catch (PersistenceException ex) {
            return false;
        }
    }

    @Override
    public void releaseKey(String key) {
        jpaRepository.deleteByKeyDirect(key);
    }
}
