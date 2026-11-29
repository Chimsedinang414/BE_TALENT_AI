package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.WebhookLogJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.WebhookLogJpaRepository;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import com.searchjob.payment.domain.model.WebhookAuditLog;
import org.springframework.stereotype.Component;

/** Outbound persistence adapter bridging {@link WebhookAuditPersistencePort} to Spring Data JPA. */
@Component
public class WebhookAuditPersistenceAdapter implements WebhookAuditPersistencePort {

    private final WebhookLogJpaRepository jpaRepository;
    private final PaymentPersistenceMapper mapper;

    public WebhookAuditPersistenceAdapter(WebhookLogJpaRepository jpaRepository, PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public WebhookAuditLog saveWebhookAudit(WebhookAuditLog log) {
        WebhookLogJpaEntity saved = jpaRepository.save(mapper.toEntity(log));
        return mapper.toDomain(saved);
    }
}
