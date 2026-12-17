package com.searchjob.chat.adapter.in.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.model.JobContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Rejecting one application never closes the shared inbox.
 */
@Component
public class ApplicationLifecycleKafkaConsumer {

    private static final Logger log = LoggerFactory.getLogger(ApplicationLifecycleKafkaConsumer.class);

    private final ConversationUseCase chatUseCase;
    private final ObjectMapper mapper;

    public ApplicationLifecycleKafkaConsumer(ConversationUseCase chatUseCase, ObjectMapper mapper) {
        this.chatUseCase = chatUseCase;
        this.mapper = mapper;
    }

    @KafkaListener(
            topics = "${chat.kafka.application-events-topic:searchjob.application.events}",
            groupId = "${spring.kafka.consumer.group-id:chat-consumer-group}")
    public void onApplicationEvent(String rawMessage) {
        try {
            JsonNode root = mapper.readTree(rawMessage);
            String eventType = text(root, "event_type", text(root, "eventType", ""));
            JsonNode payload = root.has("payload") ? root.get("payload") : root;
            String applicationId = text(payload, "application_id", text(payload, "applicationId", ""));
            if (applicationId.isBlank()) {
                return;
            }

            if (eventType.startsWith("interview.")) {
                InterviewEventReader.read(root, eventType, payload).ifPresent(chatUseCase::postInterviewUpdate);
                return;
            }
            if (!"application-service".equals(root.path("source_service").asText())) return;
            if ("application.withdrawn".equals(eventType)
                    || ("application.status_changed".equals(eventType) && "withdrawn".equals(payload.path("new_status").asText()))) {
                chatUseCase.withdrawApplication(applicationId);
            } else if ("application.created".equals(eventType)) {
                String company = payload.path("company_id").asText("");
                String candidate = payload.path("applicant_id").asText("");
                String job = payload.path("job_id").asText("");
                if (!company.isBlank() && !candidate.isBlank() && !job.isBlank()) {
                    chatUseCase.linkApplication(company, candidate, new JobContext(
                            applicationId, job, payload.path("job_title").asText("")));
                }
            }
        } catch (Exception ex) {
            log.error("event=chat_kafka_application_event_failed reason={}", ex.getMessage(), ex);
            throw new IllegalStateException("Failed to process application event in chat-service", ex);
        }
    }

    private static String text(JsonNode node, String field, String fallback) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            return node.get(field).asText();
        }
        return fallback;
    }
}
