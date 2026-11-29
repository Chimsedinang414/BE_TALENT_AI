package com.searchjob.notification.config;

import com.searchjob.notification.adapter.in.scheduler.EmailDeliveryScheduler;
import com.searchjob.notification.adapter.out.email.SmtpEmailAdapter;
import com.searchjob.notification.adapter.out.persistence.EmailDeliveryMongoAdapter;
import com.searchjob.notification.adapter.out.persistence.NotificationMongoAdapter;
import com.searchjob.notification.application.service.EmailDeliveryApplicationService;
import com.searchjob.notification.application.service.NotificationApplicationService;
import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.domain.port.in.NotificationUseCase;
import com.searchjob.notification.domain.port.out.EmailDeliveryRepositoryPort;
import com.searchjob.notification.domain.port.out.EmailSenderPort;
import com.searchjob.notification.domain.port.out.NotificationRepositoryPort;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import com.searchjob.notification.repository.NotificationRepository;
import com.searchjob.notification.service.EmailDeliveryAsyncDispatcher;
import com.searchjob.notification.service.EmailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.concurrent.Executor;

/**
 * Composition root for Notification Service.
 * Wires ports, adapters, and domain application services without framework leaks into domain.
 */
@Configuration
public class NotificationUseCaseConfig {

    // ── Persistence Adapters ────────────────────────────────────────────────

    @Bean
    public NotificationRepositoryPort notificationRepositoryPort(NotificationRepository repository) {
        return new NotificationMongoAdapter(repository);
    }

    @Bean
    public EmailDeliveryRepositoryPort emailDeliveryRepositoryPort(
            EmailDeliveryRepository repository,
            @Autowired(required = false) MongoTemplate mongoTemplate) {
        return new EmailDeliveryMongoAdapter(repository, mongoTemplate);
    }

    // ── Email Transmit Adapter ──────────────────────────────────────────────

    @Bean
    public EmailSenderPort emailSenderPort(EmailService emailService) {
        return new SmtpEmailAdapter(emailService);
    }

    // ── Application Services ────────────────────────────────────────────────

    @Bean
    public EmailDeliveryUseCase emailDeliveryUseCase(
            EmailDeliveryRepositoryPort emailDeliveryRepositoryPort,
            EmailSenderPort emailSenderPort,
            @Autowired(required = false) EmailDeliveryAsyncDispatcher asyncDispatcher,
            @Value("${notification.email.max-retries:5}") int maxRetries) {

        Executor executor = asyncDispatcher != null ? asyncDispatcher::dispatchAsync : null;
        return new EmailDeliveryApplicationService(
                emailDeliveryRepositoryPort, emailSenderPort, executor, maxRetries);
    }

    @Bean
    public NotificationUseCase notificationUseCase(
            NotificationRepositoryPort notificationRepositoryPort,
            EmailDeliveryUseCase emailDeliveryUseCase) {
        return new NotificationApplicationService(notificationRepositoryPort, emailDeliveryUseCase);
    }

    // ── Scheduler Adapter ───────────────────────────────────────────────────

    @Bean
    public EmailDeliveryScheduler emailDeliveryScheduler(EmailDeliveryUseCase emailDeliveryUseCase) {
        return new EmailDeliveryScheduler(emailDeliveryUseCase);
    }
}
