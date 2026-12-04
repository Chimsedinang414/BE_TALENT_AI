package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.IdempotencyKeyJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.IdempotencyKeyJpaRepository;
import com.searchjob.payment.application.port.out.IdempotencyPersistencePort;
import com.searchjob.payment.domain.model.IdempotencyRecord;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
        // A duplicate INSERT exception aborts a PostgreSQL transaction, so catching it
        // and then querying the cached response is unsafe. Claim without raising a constraint error.
        return entityManager.createNativeQuery("""
                INSERT INTO payment.idempotency_keys(key,request_hash,response_status,response_body,expires_at)
                VALUES (:key,:hash,:status,:body,:expiry) ON CONFLICT DO NOTHING
                """)
                .setParameter("key",placeholder.getKey())
                .setParameter("hash",placeholder.getRequestHash())
                .setParameter("status",placeholder.getResponseStatus())
                .setParameter("body",placeholder.getResponseBody())
                .setParameter("expiry",placeholder.getExpiresAt())
                .executeUpdate()==1;
    }

    @Override
    public void releaseKey(String key) {
        jpaRepository.deleteByKeyDirect(key);
    }
}
