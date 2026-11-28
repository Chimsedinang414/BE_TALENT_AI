package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.OutboxEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

/** Spring Data JPA repository for {@link OutboxEventJpaEntity}. */
@Repository
public interface OutboxJpaRepository extends JpaRepository<OutboxEventJpaEntity, Long> {

    @Query(
            value = "SELECT * FROM payment.outbox "
                    + "WHERE published_at IS NULL AND dead_lettered_at IS NULL "
                    + "ORDER BY created_at ASC LIMIT 50 FOR UPDATE SKIP LOCKED",
            nativeQuery = true
    )
    List<OutboxEventJpaEntity> findUnpublishedEvents();

    @Modifying
    @Query("DELETE FROM OutboxEventJpaEntity o WHERE o.publishedAt IS NOT NULL AND o.publishedAt < :cutoff")
    int deletePublishedBefore(@Param("cutoff") Instant cutoff);
}
