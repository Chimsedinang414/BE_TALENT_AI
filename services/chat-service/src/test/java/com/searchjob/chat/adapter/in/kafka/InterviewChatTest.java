package com.searchjob.chat.adapter.in.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClients;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.searchjob.chat.adapter.in.web.dto.ChatWebDtos.MessageResponse;
import com.searchjob.chat.adapter.out.persistence.ConversationMongoAdapter;
import com.searchjob.chat.adapter.out.persistence.MessageMongoAdapter;
import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.application.service.ChatApplicationService;
import com.searchjob.chat.application.service.ChatDependencies;
import com.searchjob.chat.domain.model.*;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeMessagePayload;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class InterviewChatTest {
    private static final Instant NOW = Instant.parse("2026-12-13T03:00:00Z");
    private static final Duration TTL = Duration.ofDays(90);

    private String event(String type, String status, int version) {
        return """
                {"source_service":"application-service","event_type":"interview.%s","payload":{
                  "application_id":"app","company_id":"co","job_id":"job","applicant_id":"candidate",
                  "recruiter_id":"recruiter","interview_id":"11111111-1111-4111-8111-111111111111",
                  "interview_version":%d,"invitation_revision":1,"invitation_status":"%s",
                  "start_time":"2026-12-15T01:00:00Z","end_time":"2026-12-15T02:00:00Z",
                  "timezone":"Asia/Ho_Chi_Minh","mode":"offline","location":"Đà Nẵng",
                  "applicant_email":"private@example.com","interviewers":["private"],"message":"private"}}
                """.formatted(type, version, status);
    }

    @Test
    void projectsPublishedChangesIntoHistoryInboxAndRealtimeOnlyOnce() throws Exception {
        MongoServer server = new MongoServer(new MemoryBackend());
        try (var client = MongoClients.create(server.bindAndGetConnectionString())) {
            var mongo = new MongoTemplate(client, "test");
            mongo.getCollection("messages").createIndex(Indexes.ascending("convId", "senderId", "clientMsgId"),
                    new IndexOptions().unique(true));
            var chats = new ConversationMongoAdapter(mongo);
            var messages = new MessageMongoAdapter(mongo);
            var blocks = mock(ChatBlockRepositoryPort.class);
            var live = mock(RealtimeChatPort.class);
            var service = new ChatApplicationService(new ChatDependencies(chats, messages, blocks, null, null,
                    live, null, null, user -> "co"), new ChatPolicySettings(TTL, 3), Clock.fixed(NOW, ZoneOffset.UTC));
            var mapper = new ObjectMapper().findAndRegisterModules()
                    .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
            var consumer = new ApplicationLifecycleKafkaConsumer(service, mapper);
            String invite = event("invited", "pending", 1);
            consumer.onApplicationEvent(invite);
            assertThat(chats.findByApplicationId("app")).isEmpty();

            var context = new ApplicationContext("app", "job", "co", "candidate", "shortlisted",
                    new ConversationSnapshot("Java", "Company", null, "An", null));
            var chat = chats.save(Conversation.initiate(context, "recruiter", NOW, TTL));
            consumer.onApplicationEvent(invite.replace("pending", "draft"));
            consumer.onApplicationEvent(invite.replace("candidate", "someone"));
            consumer.onApplicationEvent(invite.replace("recruiter\"", "other\""));
            consumer.onApplicationEvent(invite.replace("Asia/Ho_Chi_Minh", "invalid"));
            when(blocks.isBlocked("candidate", "co")).thenReturn(true);
            consumer.onApplicationEvent(invite);
            assertThat(messages.findBefore(chat.id(), null, 10).items()).isEmpty();
            when(blocks.isBlocked("candidate", "co")).thenReturn(false);

            consumer.onApplicationEvent(invite);
            consumer.onApplicationEvent(invite);
            var first = messages.findBefore(chat.id(), null, 10).items().getFirst();
            assertThat(first.type()).isEqualTo(MessageType.SYSTEM);
            assertThat(first.content()).contains("15/12/2026 08:00");
            assertThat(first.interview().location()).isEqualTo("Đà Nẵng");
            assertThat(first.expireAt()).isEqualTo(NOW.plus(TTL));
            String json = mapper.writeValueAsString(MessageResponse.from(first));
            assertThat(json).doesNotContain("private", "expireAt");
            String liveJson = mapper.writeValueAsString(RealtimeMessagePayload.from(first));
            assertThat(mapper.readTree(json)).isEqualTo(mapper.readTree(liveJson));
            for (String user : new String[]{"candidate", "recruiter"}) {
                verify(live).publishEventToUser(eq(user), argThat(e -> e.eventType().equals("MESSAGE_CREATED")
                        && ((Map<?, ?>) e.payload()).get("message").equals(RealtimeMessagePayload.from(first))));
            }
            consumer.onApplicationEvent(event("responded", "accepted", 2));
            consumer.onApplicationEvent(event("rescheduled", "pending", 3).replace("12-15", "12-17"));
            consumer.onApplicationEvent(event("responded", "declined", 4));
            consumer.onApplicationEvent(event("cancelled", "declined", 5));
            consumer.onApplicationEvent(invite);
            var history = messages.findBefore(chat.id(), null, 10).items();
            assertThat(history).extracting(m -> m.interview().status())
                    .containsExactly("cancelled", "declined", "pending", "accepted", "pending");
            assertThat(history.get(2).content()).contains("17/12/2026");
            var inbox = chats.findById(chat.id()).orElseThrow();
            assertThat(inbox.candidateUnreadCount()).isEqualTo(3);
            assertThat(inbox.recruiterUnreadCount()).isEqualTo(2);
            assertThat(inbox.lastMessage().id()).isEqualTo(history.getFirst().id());
            assertThat(inbox.status()).isEqualTo(ConversationStatus.PENDING_REPLY);
            assertThat(inbox.pendingMessageCount()).isZero();
            assertThat(inbox.totalRecruiterMessages()).isZero();
            consumer.onApplicationEvent(event("invited", "pending", 6)
                    .replace("\"app\"", "\"second\"").replace("\"job\"", "\"other-job\""));
            var other = messages.findBefore(chat.id(), null, 10).items().getFirst();
            assertThat(other.context().applicationId()).isEqualTo("second");
            assertThat(other.context().jobId()).isEqualTo("other-job");
            inbox = chats.findById(chat.id()).orElseThrow();
            inbox.withdraw("second", NOW);
            inbox.withdraw("app", NOW);
            chats.save(inbox);
            consumer.onApplicationEvent(event("invited", "pending", 7));
            assertThat(messages.findBefore(chat.id(), null, 10).items()).hasSize(6);
            var text = ChatMessage.createText(chat.id(), "candidate", "normal", "Hello", NOW, NOW.plus(TTL), null, null);
            assertThat(mapper.writeValueAsString(MessageResponse.from(text))).doesNotContain("interview");
        } finally {
            server.shutdownNow();
        }
    }
}
