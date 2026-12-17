package com.searchjob.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.searchjob.notification.adapter.in.web.RedisNotificationFanout;
import com.searchjob.notification.adapter.out.messaging.RealtimeNotificationEnvelope;
import com.searchjob.notification.adapter.out.messaging.RedisNotificationCreatedPublisher;
import com.searchjob.notification.adapter.out.persistence.NotificationMongoAdapter;
import com.searchjob.notification.application.service.NotificationApplicationService;
import com.searchjob.notification.domain.port.in.EmailDeliveryUseCase;
import com.searchjob.notification.dto.RegisterDeviceRequest;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.NotificationDevice;
import com.searchjob.notification.entity.NotificationPreferences;
import com.searchjob.notification.entity.PushDelivery;
import com.searchjob.notification.event.KafkaNotificationConsumer;
import com.searchjob.notification.repository.NotificationRepository;
import com.searchjob.notification.repository.NotificationDeviceRepository;
import com.searchjob.notification.repository.NotificationPreferencesRepository;
import com.searchjob.notification.repository.PushDeliveryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@EnabledIfEnvironmentVariable(named = "PUSH_TEST_MONGO_PORT", matches = "[0-9]+")
class AndroidPushMongoTest {
    private static final String INSTALL = "c2be6492-0f00-44c6-a8b9-38f232f31c04";
    private MongoClient client;
    private MongoTemplate mongo;
    private NotificationDeviceService registration;
    private NotificationDeviceRepository devices;
    private NotificationPreferencesRepository preferences;
    private PushDeliveryRepository deliveries;
    private PushNotificationDeliveryService push;
    private FirebaseMessaging firebase;

    @BeforeEach
    void setUp() {
        client = MongoClients.create("mongodb://127.0.0.1:" + System.getenv("PUSH_TEST_MONGO_PORT"));
        mongo = new MongoTemplate(client, "push_test_" + UUID.randomUUID().toString().replace("-", ""));
        var repos = new MongoRepositoryFactory(mongo);
        devices = repos.getRepository(NotificationDeviceRepository.class);
        deliveries = repos.getRepository(PushDeliveryRepository.class);
        preferences = repos.getRepository(NotificationPreferencesRepository.class);
        registration = new NotificationDeviceService(mongo);
        firebase = mock(FirebaseMessaging.class);
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("firebase", firebase);
        push = new PushNotificationDeliveryService(deliveries, devices, preferences, mongo,
                beans.getBeanProvider(FirebaseMessaging.class));
    }

    @AfterEach
    void close() {
        client.close();
    }

    private NotificationDevice register(String user, String token, String installation) {
        return registration.register(user, new RegisterDeviceRequest(token, "ANDROID", installation));
    }

    @Test
    void upgradesLegacyDeviceRotatesAndProtectsOwnership() {
        var old = new NotificationDevice();
        old.id = "legacy-id";
        old.recipientId = "alice";
        old.token = "token1";
        old.platform = "android";
        devices.insert(old);
        assertThat(register("alice", "token1", INSTALL).id).isEqualTo(old.id);
        assertThat(register("alice", "token2", INSTALL).id).isEqualTo(old.id);
        assertThat(register("alice", "token2", null).installationId).isEqualTo(INSTALL);
        assertThat(devices.findAll()).extracting(d -> d.token).containsExactly("token2");
        assertThatThrownBy(() -> register("bob", "token2", null)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
        assertThatThrownBy(() -> register("bob", "different", INSTALL)).hasMessageContaining("409");
        assertThatThrownBy(() -> registration.unregister("bob", old.id)).hasMessageContaining("404");
        assertThat(devices.findById(old.id).orElseThrow().token).isEqualTo("token2");
        registration.unregister("alice", old.id);
        assertThat(register("bob", "token2", INSTALL).id).isNotEqualTo(old.id);
    }

    @Test
    void concurrentRegistrationIsIdempotentAndDoesNotMergeOtherDevices() {
        var ids = IntStream.range(0, 10).parallel().mapToObj(i -> register("alice", "first", INSTALL).id).toList();
        assertThat(ids).containsOnly(ids.getFirst());
        register("alice", "second", null);
        register("alice", "third", null);
        assertThatThrownBy(() -> register("alice", "second", INSTALL)).hasMessageContaining("409");
        assertThat(devices.count()).isEqualTo(3);
    }

    @Test
    void retriesOnlyFailedDeviceWithCurrentTokenAndDeduplicatesEvents() throws Exception {
        register("alice", "healthy", null);
        var rotating = register("alice", "unavailable", INSTALL);
        List<String> tokens = new CopyOnWriteArrayList<>();
        when(firebase.send(any(Message.class))).thenAnswer(call -> {
            String token = (String) ReflectionTestUtils.getField(call.getArgument(0, Message.class), "token");
            tokens.add(token);
            if ("unavailable".equals(token)) throw failure(MessagingErrorCode.UNAVAILABLE);
            return "accepted";
        });
        push.enqueue(event(), "same");
        push.enqueue(event(), "same");
        await().untilAsserted(() -> assertThat(only().retryCount).isEqualTo(1));
        assertThat(only().pendingDeviceIds).containsExactly(rotating.id);
        register("alice", "refreshed", INSTALL);
        retry();
        assertThat(only().status).isEqualTo(PushDelivery.SENT);
        assertThat(tokens).containsExactlyInAnyOrder("healthy", "unavailable", "refreshed");
    }

    @Test
    void removesOnlyUnregisteredTokenAndDoesNotRetryInvalidPayload() throws Exception {
        register("alice", "expired", null);
        register("alice", "valid", null);
        when(firebase.send(any(Message.class))).thenAnswer(call -> {
            Object token = ReflectionTestUtils.getField(call.getArgument(0, Message.class), "token");
            throw failure("expired".equals(token) ? MessagingErrorCode.UNREGISTERED : MessagingErrorCode.INVALID_ARGUMENT);
        });
        push.enqueue(event(), "invalid");
        await().untilAsserted(() -> assertThat(only().status).isEqualTo(PushDelivery.FAILED_PERMANENT));
        assertThat(only().lastError).isEqualTo("INVALID_ARGUMENT");
        assertThat(devices.findAll()).extracting(d -> d.token).containsExactly("valid");
    }

    @Test
    void staleFirebaseErrorCannotDeleteRotatedToken() throws Exception {
        register("alice", "expired", INSTALL);
        when(firebase.send(any(Message.class))).thenAnswer(call -> {
            register("alice", "new", INSTALL);
            throw failure(MessagingErrorCode.UNREGISTERED);
        });
        push.enqueue(event(), "rotation");
        await().untilAsserted(() -> assertThat(only().status).isEqualTo(PushDelivery.SKIPPED));
        assertThat(devices.findAll()).extracting(d -> d.token).containsExactly("new");
    }

    @Test
    void skipsLoggedOutDevicesAndDisabledPreferencesOnRetry() throws Exception {
        var out = register("alice", "logout", null);
        register("alice", "second", null);
        var unavailable = failure(MessagingErrorCode.UNAVAILABLE);
        when(firebase.send(any(Message.class))).thenThrow(unavailable);
        push.enqueue(event(), "logout");
        await().untilAsserted(() -> assertThat(only().retryCount).isEqualTo(1));
        registration.unregister("alice", out.id);
        register("bob", "logout", null);
        retry();
        verify(firebase, times(3)).send(any(Message.class));
        var pref = new NotificationPreferences();
        pref.recipientId = "alice";
        pref.preferences = Map.of(event().type, new NotificationPreferences.Channels(true, true, false));
        preferences.save(pref);
        retry();
        verifyNoMoreInteractions(firebase);
        assertThat(only().pendingDeviceIds).isEmpty();
    }

    @Test
    void recoversStaleClaimWithOnlyUnfinishedTargets() throws Exception {
        var first = register("alice", "already-accepted", null);
        var second = register("alice", "pending", null);
        PushDelivery interrupted = new PushDelivery();
        interrupted.id = "interrupted";
        interrupted.notificationId = "recovered";
        interrupted.recipientId = first.recipientId;
        interrupted.type = "chat_message";
        interrupted.status = PushDelivery.SENDING;
        interrupted.updatedAt = Instant.EPOCH;
        interrupted.acceptedCount = 1;
        interrupted.pendingDeviceIds = List.of(second.id);
        deliveries.insert(interrupted);
        push.dispatchDue();
        assertThat(only().acceptedCount).isEqualTo(2);
        assertThat(only().status).isEqualTo(PushDelivery.SENT);
        verify(firebase).send(argThat(message -> "pending".equals(ReflectionTestUtils.getField(message, "token"))));
    }

    @Test
    void failsAfterBoundedRetriesWithoutSavingSensitiveExceptionMessages() throws Exception {
        register("alice", "device", null);
        when(firebase.send(any(Message.class))).thenThrow(new IllegalStateException("secret token"));
        push.enqueue(event(), "retry-limit");
        await().untilAsserted(() -> assertThat(only().retryCount).isEqualTo(1));
        for (int i = 0; i < 5; i++) retry();
        assertThat(only().status).isEqualTo(PushDelivery.FAILED_PERMANENT);
        assertThat(only().lastError).isEqualTo("FCM_SEND_FAILED");
        verify(firebase, times(5)).send(any(Message.class));
    }

    @Test
    void firebaseFailureAndEventReplayPreserveWebNotificationAndUnreadCount() throws Exception {
        register("alice", "device", INSTALL);
        var unavailable = failure(MessagingErrorCode.UNAVAILABLE);
        when(firebase.send(any(Message.class))).thenThrow(unavailable);
        var mapper = new ObjectMapper().findAndRegisterModules();
        var redis = mock(StringRedisTemplate.class);
        var socket = mock(SimpMessagingTemplate.class);
        var mail = mock(EmailDeliveryUseCase.class);
        var repository = new MongoRepositoryFactory(mongo).getRepository(NotificationRepository.class);
        var service = new NotificationApplicationService(new NotificationMongoAdapter(repository, mongo),
                mail, preferences, new RedisNotificationCreatedPublisher(redis, mapper, "test-topic"), null, push);
        var consumer = new KafkaNotificationConsumer(service, mapper);
        String feedback = "Phản hồi cho ứng viên. ".repeat(25);
        String event = """
                {"event_id":"review-1","event_type":"application.status_changed","payload":{
                  "applicant_id":"alice","applicant_email":"alice@example.test","job_id":"job-1",
                  "application_id":"app-1","job_title":"Java","new_status":"reviewing","note":"%s"}}
                """.formatted(feedback.strip());
        consumer.handleApplicationEvents(event);
        await().untilAsserted(() -> assertThat(only().retryCount).isEqualTo(1));
        consumer.handleApplicationEvents(event);
        retry();

        var page = service.getNotifications("alice", true, 0, 10);
        assertThat(page.unreadCount()).isEqualTo(1);
        assertThat(page.items()).hasSize(1);
        var web = page.items().getFirst();
        assertThat(web.body()).endsWith(feedback.strip());
        assertThat(web.actionUrl()).isEqualTo("/applications/app-1");
        assertThat(web.metadata()).containsEntry("applicationId", "app-1").containsEntry("jobId", "job-1");
        assertThat(service.getUnreadCount("bob")).isZero();
        verify(mail, atLeastOnce()).enqueueAndDispatch(argThat(n -> n.body.equals(web.body())), anyString());

        var json = ArgumentCaptor.forClass(String.class);
        verify(redis).convertAndSend(eq("test-topic"), json.capture());
        new RedisNotificationFanout(mapper, socket).onMessage(
                new DefaultMessage(new byte[0], json.getValue().getBytes(StandardCharsets.UTF_8)), null);
        var envelope = ArgumentCaptor.forClass(RealtimeNotificationEnvelope.class);
        verify(socket).convertAndSendToUser(eq("alice"), eq("/queue/notifications"), envelope.capture());
        assertThat(envelope.getValue().notification().id()).isEqualTo(web.id());
        assertThat(envelope.getValue().notification().body()).isEqualTo(web.body());
        assertThat(envelope.getValue().unreadCount()).isEqualTo(1);
        service.markAsRead("alice", web.id());
        assertThat(service.getUnreadCount("alice")).isZero();
        verify(firebase, times(2)).send(any(Message.class));
    }

    @Test
    void replayedSubmissionCreatesOneWebEntryPerUserAndOnlyTargetsRegisteredRecruiter() throws Exception {
        register("recruiter", "recruiter-device", INSTALL);
        register("other", "unrelated-device", null);
        var repository = new MongoRepositoryFactory(mongo).getRepository(NotificationRepository.class);
        var service = new NotificationApplicationService(new NotificationMongoAdapter(repository, mongo),
                null, preferences, null, null, push);
        var consumer = new KafkaNotificationConsumer(service, new ObjectMapper());
        String event = """
                {"event_type":"application.created","event_id":"submission-1","payload":{
                  "application_id":"app-1","job_id":"job-1","recruiter_id":"recruiter",
                  "applicant_id":"candidate","applicant_name":"An","job_title":"Java"}}
                """;
        consumer.handleApplicationEvents(event);
        consumer.handleApplicationEvents(event);
        await().untilAsserted(() -> assertThat(only().status).isEqualTo(PushDelivery.SENT));
        assertThat(service.getUnreadCount("candidate")).isOne();
        assertThat(service.getUnreadCount("recruiter")).isOne();
        assertThat(service.getUnreadCount("other")).isZero();
        assertThat(only().type).isEqualTo("recruiter_new_application");
        assertThat(only().data).containsEntry("applicationId", "app-1").containsEntry("jobId", "job-1");
        verify(firebase).send(argThat(message -> "recruiter-device".equals(ReflectionTestUtils.getField(message, "token"))));
    }

    private Notification event() {
        var item = new Notification();
        item.id = "notification";
        item.type = "application_status_changed";
        item.subject = "Status";
        item.body = "Reviewed";
        item.recipientId = "alice";
        return item;
    }

    private FirebaseMessagingException failure(MessagingErrorCode code) {
        var error = mock(FirebaseMessagingException.class);
        when(error.getMessagingErrorCode()).thenReturn(code);
        return error;
    }

    private PushDelivery only() {
        List<PushDelivery> all = deliveries.findAll();
        assertThat(all).hasSize(1);
        return all.getFirst();
    }

    private void retry() {
        var delivery = only();
        delivery.nextRetryAt = Instant.EPOCH;
        deliveries.save(delivery);
        push.dispatchDue();
    }
}
