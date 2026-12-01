package com.searchjob.application.infrastructure.messaging;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.apache.kafka.clients.consumer.ConsumerRecord;

@Component
public final class ApplicationCdcListener {
    private final ApplicationCdcProjector projector;
    public ApplicationCdcListener(ApplicationCdcProjector projector) { this.projector = projector; }

    @KafkaListener(id = "applicationProjection", groupId = "${application.cqrs.consumer-group:application-projection-v1}",
            topics = {"${application.cqrs.applications-topic:application-cdc.application.applications}",
                    "${application.cqrs.history-topic:application-cdc.application.status_history}"},
            autoStartup = "${application.cqrs.consumer-enabled:true}", containerFactory = "applicationCdcListenerFactory")
    public void consume(ConsumerRecord<String, String> record) { projector.project(record.value()); }
}
