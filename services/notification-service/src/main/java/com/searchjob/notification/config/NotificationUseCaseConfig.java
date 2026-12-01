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
import com.searchjob.notification.domain.port.out.NotificationCreatedPublisher;
import com.searchjob.notification.domain.port.out.PushNotificationUseCase;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import com.searchjob.notification.repository.NotificationRepository;
import com.searchjob.notification.repository.NotificationPreferencesRepository;
import com.searchjob.notification.service.EmailDeliveryAsyncDispatcher;
import com.searchjob.notification.service.UnreadCountCache;
import com.searchjob.notification.service.EmailUnsubscribeTokenService;
import com.searchjob.notification.service.EmailBounceService;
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
    public NotificationRepositoryPort notificationRepositoryPort(
            NotificationRepository repository, MongoTemplate mongoTemplate) {
        return new NotificationMongoAdapter(repository, mongoTemplate);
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
            @Value("${notification.email.max-retries:5}") int maxRetries,
            @Value("${notification.email.digest-window-minutes:15}") int digestWindowMinutes,
            EmailUnsubscribeTokenService unsubscribeTokens,
            EmailBounceService bounceService) {

        Executor executor = asyncDispatcher != null ? asyncDispatcher::dispatchAsync : null;
        return new EmailDeliveryApplicationService(
                emailDeliveryRepositoryPort, emailSenderPort, executor, maxRetries,
                digestWindowMinutes, unsubscribeTokens, bounceService);
    }

    @Bean
    public NotificationUseCase notificationUseCase(
            NotificationRepositoryPort notificationRepositoryPort,
            EmailDeliveryUseCase emailDeliveryUseCase,
            NotificationPreferencesRepository preferencesRepository,
            NotificationCreatedPublisher createdPublisher,
            UnreadCountCache unreadCountCache,
            PushNotificationUseCase pushNotifications) {
        return new NotificationApplicationService(
                notificationRepositoryPort, emailDeliveryUseCase, preferencesRepository, createdPublisher,
                unreadCountCache, pushNotifications);
    }

    // ── Scheduler Adapter ───────────────────────────────────────────────────

    @Bean
    public EmailDeliveryScheduler emailDeliveryScheduler(EmailDeliveryUseCase emailDeliveryUseCase) {
        return new EmailDeliveryScheduler(emailDeliveryUseCase);
    }
}
