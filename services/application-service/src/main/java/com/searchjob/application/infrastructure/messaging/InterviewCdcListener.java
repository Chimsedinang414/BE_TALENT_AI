package com.searchjob.application.infrastructure.messaging;

import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.apache.kafka.clients.consumer.ConsumerRecord;

@Component
public final class InterviewCdcListener {
    private final InterviewCdcProjector projector;
    public InterviewCdcListener(InterviewCdcProjector projector) { this.projector = projector; }
    @KafkaListener(id="interviewProjection", groupId="${application.cqrs.consumer-group:application-projection-v1}-interviews",
            topics={"${application.cqrs.interviews-topic:application-cdc.application.interviews}",
                    "${application.cqrs.interview-history-topic:application-cdc.application.interview_history}"},
            autoStartup="${application.cqrs.consumer-enabled:true}", containerFactory="applicationCdcListenerFactory")
    public void consume(ConsumerRecord<String, String> record) { projector.project(record.value()); }
}
