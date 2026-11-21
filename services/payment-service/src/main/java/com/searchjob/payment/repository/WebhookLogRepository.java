package com.searchjob.payment.repository;

import com.searchjob.payment.entity.WebhookLog;
import com.searchjob.payment.application.port.out.WebhookAuditPersistencePort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface WebhookLogRepository extends JpaRepository<WebhookLog, Long>, WebhookAuditPersistencePort {

    @Override
    default WebhookLog saveWebhookAudit(WebhookLog log) { return save(log); }
}
