package com.searchjob.chat.application.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.searchjob.chat.adapter.out.persistence.*;
import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.*;
import com.searchjob.chat.domain.port.in.BulkMessageUseCase.*;
import com.searchjob.chat.domain.port.in.ConversationUseCase.StartConversationCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.EditMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.DeleteMessageCommand;
import com.searchjob.chat.domain.port.out.*;
import de.bwaldvogel.mongo.MongoServer;
import de.bwaldvogel.mongo.backend.memory.MemoryBackend;
import org.junit.jupiter.api.*;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BulkMessageServiceTest {
    private final Clock clock = Clock.systemUTC();
    private final ChatRateLimitPort quota = mock(ChatRateLimitPort.class);
    private final RealtimeChatPort live = mock(RealtimeChatPort.class);
    private final JobAttachmentPort jobs = mock(JobAttachmentPort.class);
    private final ApplicationVerificationPort apps = mock(ApplicationVerificationPort.class);
    private MongoServer server;
    private MongoClient client;
    private MongoTemplate mongo;
    private BulkRequestMongoAdapter requests;
    private ChatApplicationService chat;
    private BulkMessageService bulk;
    private ConversationMongoAdapter chats;
    private MessageMongoAdapter history;

    @BeforeEach
    void setup() {
        // Optional integration mode is restricted to a local replica set and a new disposable test database.
        String port = System.getenv("CHAT_TEST_MONGO_PORT");
        if (port == null) {
            server = new MongoServer(new MemoryBackend());
            client = MongoClients.create(server.bindAndGetConnectionString());
        } else {
            client = MongoClients.create("mongodb://127.0.0.1:" + Integer.parseInt(port)
                    + "/?directConnection=true&serverSelectionTimeoutMS=5000");
        }
        mongo = new MongoTemplate(client, "bulk_test_" + UUID.randomUUID());
        mongo.getCollection("conversations").createIndex(Indexes.ascending("companyId", "candidateId"),
                new IndexOptions().unique(true));
        mongo.getCollection("messages").createIndex(Indexes.ascending("convId", "senderId", "clientMsgId"),
                new IndexOptions().unique(true));
        mongo.createCollection("chat_blocks");
        requests = port != null ? new BulkRequestMongoAdapter(mongo) : new BulkRequestMongoAdapter(mongo) {
            @Override protected void requireTransactions() {}
            @Override public <T> T inTransaction(Supplier<T> work) { return work.get(); }
        };
        chats = new ConversationMongoAdapter(mongo);
        history = new MessageMongoAdapter(mongo);
        CompanyScopePort scope = user -> "company";
        when(apps.verifyForRecruiter(anyString(), eq("token"), eq("trace"))).thenAnswer(call -> {
            String id = call.getArgument(0);
            if (id.equals("missing")) throw new ChatDomainException(ChatErrorCode.APPLICATION_NOT_FOUND, "missing");
            String candidate = switch (id) {
                case "old", "new", "pulled" -> "one";
                case "self" -> "hr";
                default -> id;
            };
            String status = switch (id) {
                case "pulled", "withdrawn" -> "withdrawn";
                case "old" -> "rejected";
                default -> "submitted";
            };
            return new ApplicationContext(id, "job-" + id, id.equals("foreign") ? "other" : "company",
                    candidate, status, new ConversationSnapshot("Job", "Co", null, "Name " + candidate, null));
        });
        chat = new ChatApplicationService(new ChatDependencies(chats, history, new ChatBlockMongoAdapter(mongo),
                apps, null, live, mock(OfflinePushNotificationPort.class), quota, scope), ChatPolicySettings.defaults(), clock);
        bulk = new BulkMessageService(chat, apps, scope, quota, jobs, requests, clock);
    }

    @AfterEach
    void close() {
        bulk.close();
        client.close();
        if (server != null) server.shutdownNow();
    }

    private Command command(String batch, List<String> ids) {
        return new Command("hr", true, "token", "trace", batch, ids, "Hello {{candidateName}}", null);
    }

    @Test
    void deduplicatesAcrossJobsAndKeepsASeparatePublicAttachmentInHistoryAndRealtime() {
        var attached = new AttachedJob("offer", "Developer");
        when(jobs.verifyPublished("offer", "company")).thenReturn(attached);
        var cmd = new Command("hr", true, "token", "trace", "batch", List.of("pulled", "old", "new", "new", "two"),
                "Hello {{candidateName}}", "offer");
        var r = bulk.send(cmd);
        assertThat(r.successCount()).isEqualTo(2);
        assertThat(r.duplicatesRemoved()).isEqualTo(3);
        assertThat(r.totalCandidates()).isEqualTo(2);
        var first = chats.findByPair("company", "one").orElseThrow();
        assertThat(first.contexts()).extracting(JobContext::applicationId).containsExactly("old", "new");
        var msg = history.findBefore(first.id(), null, 10).items().getFirst();
        assertThat(msg.content()).isEqualTo("Hello Name one");
        assertThat(msg.context().applicationId()).isEqualTo("old");
        assertThat(msg.attachedJob()).isEqualTo(attached);
        assertThat(bulk.send(cmd)).isEqualTo(r);
        verify(live).publishEventToUser(eq("one"), argThat(event -> event.eventType().equals("MESSAGE_CREATED")
                && ((java.util.Map<?, ?>) event.payload()).get("message").equals(RealtimeChatPort.RealtimeMessagePayload.from(msg))));
        verify(live).publishEventToUser(eq("two"), any());
        verify(quota).checkBulkAllowed("hr");
        verify(apps).verifyForRecruiter("new", "token", "trace");
        assertThat(mongo.getCollection("messages").countDocuments()).isEqualTo(2);
        assertThat(mongo.getCollection("chat_bulk_requests").find().first().toJson()).doesNotContain("Hello", "token");
        assertThatThrownBy(() -> bulk.send(command("batch", List.of("other"))))
                .isInstanceOfSatisfying(ChatDomainException.class,
                        ex -> assertThat(ex.errorCode()).isEqualTo(ChatErrorCode.BULK_REQUEST_CONFLICT));
    }

    @Test
    void invalidOrBlockedRecipientsDoNotStopOtherRecipientsOrLeakForeignIdentities() {
        new ChatBlockMongoAdapter(mongo).block("blocked", "company", "hr", Instant.now());
        var r = bulk.send(command("batch", List.of("blocked", "missing", "foreign", "self", "withdrawn", "valid")));
        assertThat(r.failedCount()).isEqualTo(5);
        assertThat(r.successCount()).isEqualTo(1);
        assertThat(r.results()).extracting(Delivery::reason).containsExactlyInAnyOrder(
                "CHAT_BLOCKED", "APPLICATION_NOT_FOUND", "CHAT_FORBIDDEN", "CHAT_FORBIDDEN", "APPLICATION_CLOSED", null);
        assertThat(r.results()).filteredOn(d -> d.applicationId().equals("foreign"))
                .allMatch(d -> d.candidateId() == null && d.conversationId() == null);
        assertThat(mongo.getCollection("conversations").countDocuments()).isOne();
        verify(live).publishEventToUser(eq("valid"), any());
        verify(live).publishEventToUser(any(), any());
    }

    @Test
    void sharesTheOrdinaryPendingCapAndReplaysTheLastSuccessfulSlot() {
        String id = chat.startConversation(new StartConversationCommand("hr", true, "token", "old",
                "ordinary", "Hello", "trace")).message().conversationId();
        bulk.send(command("b", List.of("new")));
        var last = command("c", List.of("old"));
        assertThat(bulk.send(last).results().getFirst().conversationId()).isEqualTo(id);
        assertThat(bulk.send(last).successCount()).isOne();
        assertThat(bulk.send(command("d", List.of("new"))).results().getFirst().reason())
                .isEqualTo("CHAT_AWAITING_CANDIDATE_REPLY");
        assertThat(chats.findById(id).orElseThrow().candidateUnreadCount()).isEqualTo(3);
        assertThat(history.findBefore(id, null, 10).items()).hasSize(3);
    }

    @Test
    void concurrentRetryCannotSendTwice() throws Exception {
        var cmd = command("same", List.of("old", "new"));
        try (var threads = Executors.newFixedThreadPool(4)) {
            Callable<Integer> task = () -> {
                try { return bulk.send(cmd).successCount(); }
                catch (ChatDomainException ex) {
                    assertThat(ex.errorCode()).isEqualTo(ChatErrorCode.BULK_REQUEST_IN_PROGRESS);
                    return 0;
                }
            };
            int sent = 0;
            for (var future : threads.invokeAll(List.of(task, task, task, task))) sent += future.get();
            assertThat(sent).isPositive();
        }
        assertThat(mongo.getCollection("messages").countDocuments()).isOne();
        assertThat(chats.findByPair("company", "one").orElseThrow().candidateUnreadCount()).isOne();
        verify(live).publishEventToUser(eq("one"), any());
    }

    @Test
    void sendsFiftyOnlyOnceWithoutConsumingIndividualChatQuota() {
        var ids = IntStream.range(0, 50).mapToObj(i -> "candidate-" + i).toList();
        assertThat(bulk.send(command("fifty", ids)).successCount()).isEqualTo(50);
        verify(quota).checkBulkAllowed("hr");
        verify(quota, never()).checkSendAllowed(any());
        verify(live, times(50)).publishEventToUser(any(), any());
        assertThatThrownBy(() -> bulk.send(command("overflow", java.util.Collections.nCopies(51, "old"))))
                .isInstanceOf(ChatDomainException.class);
    }

    @Test
    void rejectionOfTheAttachmentOrQuotaAbortsBeforeCreatingAnyChat() {
        when(jobs.verifyPublished("foreign", "company")).thenThrow(
                new ChatDomainException(ChatErrorCode.INVALID_JOB_ATTACHMENT, "invalid"));
        var request = new Command("hr", true, "token", "trace", "batch", List.of("old"), "Hello", "foreign");
        assertThatThrownBy(() -> bulk.send(request)).isInstanceOf(ChatDomainException.class);
        doThrow(new ChatDomainException(ChatErrorCode.CHAT_RATE_LIMITED, "quota")).when(quota).checkBulkAllowed("hr");
        assertThatThrownBy(() -> bulk.send(command("second", List.of("old")))).isInstanceOf(ChatDomainException.class);
        verifyNoInteractions(live, apps);
        assertThat(mongo.getCollection("chat_bulk_requests").countDocuments()).isZero();
    }

    @Test
    void reclaimsAnExpiredLeaseButNeverOverwritesAnotherWorkersResults() {
        Instant now = Instant.now();
        assertThat(requests.claim("key", "hash", "first", now)).isTrue();
        assertThat(requests.claim("key", "hash", "second", now)).isFalse();
        assertThat(requests.claim("key", "hash", "second", now.plusSeconds(301))).isTrue();
        var result = new Result("request", 1, 1, 0, 1, 0, List.of());
        assertThatThrownBy(() -> requests.complete("key", "first", result)).isInstanceOf(ChatDomainException.class);
        requests.complete("key", "second", result);
        assertThat(requests.replay("key", "hash", now)).contains(result);
    }

    @Test
    void notificationFailureDoesNotInviteDuplicateSends() {
        doThrow(new IllegalStateException()).when(live).publishEventToUser(eq("one"), any());
        var request = command("batch", List.of("one", "two"));
        assertThat(bulk.send(request).successCount()).isEqualTo(2);
        assertThat(bulk.send(request).successCount()).isEqualTo(2);
        assertThat(mongo.getCollection("messages").countDocuments()).isEqualTo(2);
    }

    @Test
    void editingOrRecallingABulkMessageOnlyAffectsOneConversation() {
        var job = new AttachedJob("offer", "Java Developer");
        when(jobs.verifyPublished("offer", "company")).thenReturn(job);
        var request = new Command("hr", true, "token", "trace", "batch", List.of("old", "new", "two"),
                "Original", "offer");
        var result = bulk.send(request);
        var delivery = result.results().getFirst();
        String id = delivery.conversationId();
        String message = delivery.messageId();
        var edited = chat.editMessage(new EditMessageCommand("hr", id, message, "Updated"));
        assertThat(edited.isEdited()).isTrue();
        assertThat(edited.attachedJob()).isEqualTo(job);
        assertThat(edited.context().applicationId()).isEqualTo("old");
        assertThat(chats.findById(id).orElseThrow().lastMessage().preview()).isEqualTo("Updated");
        chat.blockRecruiter("one", id);
        assertThatThrownBy(() -> chat.deleteMessage(new DeleteMessageCommand("hr", id, message)))
                .isInstanceOfSatisfying(ChatDomainException.class,
                        e -> assertThat(e.errorCode()).isEqualTo(ChatErrorCode.CHAT_BLOCKED));
        chat.unblockRecruiter("one", id);
        var deleted = chat.deleteMessage(new DeleteMessageCommand("hr", id, message));
        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.content()).isEmpty();
        assertThat(deleted.attachedJob()).isNull();
        assertThat(bulk.send(request)).isEqualTo(result);
        assertThat(chats.findById(id).orElseThrow().contexts()).hasSize(2);
        assertThat(chats.findById(id).orElseThrow().lastMessage().preview()).isEqualTo(LastMessagePreview.RECALLED_PREVIEW_TEXT);
        var second = history.findBefore(result.results().getLast().conversationId(), null, 10).items().getFirst();
        assertThat(second.content()).isEqualTo("Original");
        assertThat(second.attachedJob()).isEqualTo(job);
    }

    @Test
    void transactionFailureRollsBackTheRecipientAndNeverPublishes() {
        Assumptions.assumeTrue(server == null, "Requires CHAT_TEST_MONGO_PORT on a replica set");
        mongo.getCollection("conversations").createIndex(Indexes.ascending("companyId"), new IndexOptions().unique(true));
        assertThat(bulk.send(command("first", List.of("one"))).successCount()).isOne();
        var failed = bulk.send(command("second", List.of("two")));
        assertThat(failed.results().getFirst().reason()).isEqualTo("DELIVERY_FAILED");
        assertThat(mongo.getCollection("messages").countDocuments()).isOne();
        verify(live, never()).publishEventToUser(eq("two"), any());
    }
}
