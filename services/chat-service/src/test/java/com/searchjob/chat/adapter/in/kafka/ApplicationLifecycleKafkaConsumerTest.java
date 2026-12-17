package com.searchjob.chat.adapter.in.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ApplicationLifecycleKafkaConsumerTest {

    @Mock
    private ConversationUseCase chatUseCase;

    private ApplicationLifecycleKafkaConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new ApplicationLifecycleKafkaConsumer(chatUseCase, new ObjectMapper());
    }

    @Test
    void should_closeConversation_when_applicationWithdrawnEventArrives() {
        String event = """
                {"source_service":"application-service","event_type":"application.withdrawn","payload":{"application_id":"app-1"}}
                """;
        consumer.onApplicationEvent(event);
        verify(chatUseCase).withdrawApplication("app-1");
    }

    @Test
    void should_keepConversationOpen_when_applicationStatusChangedToRejected() {
        String event = """
                {"source_service":"application-service","event_type":"application.status_changed","payload":{"application_id":"app-2","new_status":"rejected"}}
                """;
        consumer.onApplicationEvent(event);
        verify(chatUseCase, never()).withdrawApplication("app-2");
    }

    @Test
    void should_keepConversationOpen_when_applicationStatusChangedToHired() {
        String event = """
                {"source_service":"application-service","event_type":"application.status_changed","payload":{"application_id":"app-3","new_status":"hired"}}
                """;
        consumer.onApplicationEvent(event);
        verify(chatUseCase, never()).withdrawApplication("app-3");
    }
}
