package com.searchjob.chat.adapter.in.kafka;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Listens to {@code searchjob.application.events} and immediately locks conversations into read-only CLOSED
 * state (with 7-day shortened TTL) when an application is withdrawn or rejected.
 * Note: {@code hired} applications deliberately stay open (90-day TTL) for onboarding coordination.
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
            if ("application.withdrawn".equalsIgnoreCase(eventType)) {
                chatUseCase.closeConversationByApplicationId(applicationId);
                return;
            }
            if ("application.status_changed".equalsIgnoreCase(eventType)) {
                String newStatus = text(payload, "new_status", text(payload, "newStatus", ""));
                if ("rejected".equalsIgnoreCase(newStatus) || "withdrawn".equalsIgnoreCase(newStatus)) {
                    chatUseCase.closeConversationByApplicationId(applicationId);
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
