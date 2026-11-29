package com.searchjob.payment.adapter.out.persistence.repository;

import com.searchjob.payment.adapter.out.persistence.entity.WebhookLogJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/** Spring Data JPA repository for {@link WebhookLogJpaEntity}. */
@Repository
public interface WebhookLogJpaRepository extends JpaRepository<WebhookLogJpaEntity, Long> {
}
