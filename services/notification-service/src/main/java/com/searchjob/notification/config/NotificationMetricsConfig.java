package com.searchjob.notification.config;

import com.searchjob.notification.security.WebSocketConnectionRegistry;
import com.searchjob.notification.repository.EmailDeliveryRepository;
import com.searchjob.notification.repository.PushDeliveryRepository;
import com.searchjob.notification.entity.EmailDelivery;
import com.searchjob.notification.entity.PushDelivery;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NotificationMetricsConfig {
    public NotificationMetricsConfig(MeterRegistry registry, WebSocketConnectionRegistry connections,
                                     EmailDeliveryRepository emailDeliveries,
                                     PushDeliveryRepository pushDeliveries) {
        Gauge.builder("notification.websocket.active.connections", connections,
                        WebSocketConnectionRegistry::activeConnections)
                .description("Active authenticated notification WebSocket sessions on this instance")
                .register(registry);
        Gauge.builder("notification.delivery.pending", emailDeliveries,
                        repository -> repository.countByStatus(EmailDelivery.STATUS_PENDING))
                .tag("channel", "email").register(registry);
        Gauge.builder("notification.delivery.failed", emailDeliveries,
                        repository -> repository.countByStatus(EmailDelivery.STATUS_FAILED_PERMANENT))
                .tag("channel", "email").register(registry);
        Gauge.builder("notification.delivery.pending", pushDeliveries,
                        repository -> repository.countByStatus(PushDelivery.PENDING))
                .tag("channel", "push").register(registry);
        Gauge.builder("notification.delivery.failed", pushDeliveries,
                        repository -> repository.countByStatus(PushDelivery.FAILED_PERMANENT))
                .tag("channel", "push").register(registry);
    }
}
