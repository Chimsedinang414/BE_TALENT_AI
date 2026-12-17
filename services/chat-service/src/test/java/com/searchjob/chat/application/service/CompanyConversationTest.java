package com.searchjob.chat.application.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.searchjob.chat.adapter.out.persistence.ChatBlockMongoAdapter;
import com.searchjob.chat.adapter.out.persistence.ConversationMongoAdapter;
import com.searchjob.chat.adapter.out.persistence.MessageMongoAdapter;
import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.model.*;
import com.searchjob.chat.domain.port.in.ConversationUseCase.*;
import com.searchjob.chat.domain.port.out.*;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import org.junit.jupiter.api.*;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class CompanyConversationTest {
    private final MongoServer server = new MongoServer(new MemoryBackend());
    private MongoClient client;
    private ChatApplicationService chat;
    private ConversationMongoAdapter conversations;

    @BeforeEach
    void init() {
        client = MongoClients.create(server.bindAndGetConnectionString());
        var mongo = new MongoTemplate(client, "chat_test");
        mongo.getCollection("conversations").createIndex(Indexes.ascending("companyId", "candidateId"),
                new IndexOptions().unique(true));
        mongo.getCollection("messages").createIndex(Indexes.ascending("convId", "senderId", "clientMsgId"),
                new IndexOptions().unique(true));
        conversations = new ConversationMongoAdapter(mongo);
        ApplicationVerificationPort apps = (id, token, trace) -> new ApplicationContext(
                id, "job-" + id, id.equals("outside") ? "B" : "A", "candidate",
                id.equals("old") ? "rejected" : "submitted",
                new ConversationSnapshot("Title " + id, "Company", null, "Candidate", null));
        CompanyScopePort scope = user -> switch (user) {
            case "hr1", "hr2" -> "A";
            case "other" -> "B";
            default -> null;
        };
        chat = new ChatApplicationService(new ChatDependencies(conversations, new MessageMongoAdapter(mongo),
                new ChatBlockMongoAdapter(mongo), apps, null, mock(RealtimeChatPort.class),
                mock(OfflinePushNotificationPort.class), mock(ChatRateLimitPort.class), scope),
                new ChatPolicySettings(Duration.ofDays(90), 3), Clock.systemUTC());
    }

    @AfterEach
    void close() {
        client.close();
        server.shutdownNow();
    }

    private StartConversationResult start(String hr, String app) {
        return chat.startConversation(new StartConversationCommand(hr, true, "token", app,
                "client-" + app, "Hello " + app, "trace"));
    }

    @Test
    void twoRecruitersAndApplicationsShareHistoryAndReadStateButNotOtherCompanies() {
        String id = start("hr1", "old").message().conversationId();
        var second = start("hr2", "new").message();
        assertThat(second.conversationId()).isEqualTo(id);
        assertThat(second.context()).isEqualTo(new JobContext("new", "job-new", "Title new"));
        assertThat(start("hr2", "new").message().id()).isEqualTo(second.id());
        assertThat(chat.getUnreadSummary("candidate")).isEqualTo(new UnreadSummary(1, 2));
        var history = chat.listMessages(new ListMessagesQuery("candidate", id, null, null, 10)).items();
        assertThat(history).extracting(ChatMessage::senderId).containsExactly("hr2", "hr1");
        assertThat(history).extracting(m -> m.context().applicationId()).containsExactly("new", "old");
        var reply = chat.sendMessage(new SendMessageCommand("candidate", id, "reply", "Thanks"));
        assertThat(reply.context()).isNull();
        assertThat(chat.getUnreadSummary("hr2")).isEqualTo(new UnreadSummary(1, 1));
        chat.markRead(new MarkReadCommand("hr1", id, reply.id()));
        assertThat(chat.getUnreadSummary("hr2")).isEqualTo(new UnreadSummary(0, 0));
        assertThatThrownBy(() -> chat.getConversation("other", id)).isInstanceOf(ChatDomainException.class);
        assertThatThrownBy(() -> start("other", "old")).isInstanceOf(ChatDomainException.class);
        assertThat(start("other", "outside").message().conversationId()).isNotEqualTo(id);
        assertThat(chat.listConversations(new ListConversationsQuery("hr2", null, 20)).items()).hasSize(1);
        assertThat(chat.listConversations(new ListConversationsQuery("candidate", null, 20)).items()).hasSize(2);
    }

    @Test
    void blockAndPendingCapCannotBeBypassedBySwitchingJobs() {
        String id = start("hr1", "old").message().conversationId();
        chat.blockRecruiter("candidate", id);
        assertThatThrownBy(() -> start("hr2", "new")).isInstanceOf(ChatDomainException.class);
        assertThat(chat.getConversation("hr2", id).blockedByCandidate()).isTrue();
        assertThat(start("other", "outside").message().conversationId()).isNotEqualTo(id);
        chat.unblockRecruiter("candidate", id);
        start("hr2", "new");
        start("hr1", "third");
        assertThatThrownBy(() -> start("hr2", "fourth")).isInstanceOf(ChatDomainException.class);
        assertThat(conversations.findByApplicationId("fourth")).isEmpty();
    }

    @Test
    void withdrawingOneApplicationPreservesOtherJobsAndHistory() {
        String id = start("hr1", "old").message().conversationId();
        start("hr1", "new");
        chat.withdrawApplication("old");
        assertThatThrownBy(() -> start("hr1", "old")).isInstanceOf(ChatDomainException.class);
        chat.sendMessage(new SendMessageCommand("candidate", id, "response", "Yes"));
        chat.withdrawApplication("new");
        assertThat(chat.getConversation("candidate", id).conversation().status()).isEqualTo(ConversationStatus.CLOSED);
        chat.linkApplication("A", "candidate", new JobContext("old", "job-old", "Title old"));
        assertThat(chat.getConversation("candidate", id).conversation().status()).isEqualTo(ConversationStatus.CLOSED);
        chat.linkApplication("A", "candidate", new JobContext("third", "job-third", "Title third"));
        assertThat(chat.getConversation("candidate", id).conversation().status()).isEqualTo(ConversationStatus.ACTIVE);
        assertThat(chat.listMessages(new ListMessagesQuery("candidate", id, null, null, 10)).items()).hasSize(3);
    }

    @Test
    void simultaneousStartsKeepBothContextsAndCounters() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> start("hr1", "old"));
            var b = pool.submit(() -> start("hr2", "new"));
            assertThat(a.get().message().conversationId()).isEqualTo(b.get().message().conversationId());
        }
        var saved = conversations.findByPair("A", "candidate").orElseThrow();
        assertThat(saved.contexts()).hasSize(2);
        assertThat(saved.pendingMessageCount()).isEqualTo(2);
        assertThat(saved.candidateUnreadCount()).isEqualTo(2);
    }
}
