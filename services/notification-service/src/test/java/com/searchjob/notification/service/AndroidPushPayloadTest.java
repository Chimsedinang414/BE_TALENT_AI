package com.searchjob.notification.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.searchjob.notification.dto.RegisterDeviceRequest;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.PushDelivery;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AndroidPushPayloadTest {
    @Test
    void onlySendsRoutingIdsAndBoundsThePreview() {
        Notification source = new Notification();
        source.metadata = Map.of("applicationId", "app-1", "jobId", "job-2", "interviewId", "iv-3",
                "internalNote", "private", "conversationId", "  ");
        PushDelivery item = new PushDelivery();
        item.data = AndroidPushPayload.routingData(source);
        item.notificationId = "notification-1";
        item.type = "interview_updated";
        item.actionUrl = "/interviews/iv-3";
        item.body = "😀".repeat(2000);
        var message = AndroidPushPayload.build(item, "android-token");
        assertThat(ReflectionTestUtils.getField(message, "data")).isEqualTo(Map.of(
                "type", item.type, "actionUrl", item.actionUrl, "notificationId", item.notificationId,
                "applicationId", "app-1", "jobId", "job-2", "interviewId", "iv-3"));
        var notification = ReflectionTestUtils.getField(message, "notification");
        assertThat(ReflectionTestUtils.getField(notification, "body")).isEqualTo("😀".repeat(319) + "…");
    }

    @Test
    void supportsCurrentChatCommandWithoutForwardingArbitraryPaths() {
        Notification source = new Notification();
        source.type = "chat_message";
        source.actionUrl = "/chat/conversation-42";
        assertThat(AndroidPushPayload.routingData(source)).containsOnlyKeys("conversationId")
                .containsEntry("conversationId", "conversation-42");
        source.actionUrl = "/chat/../../secret";
        assertThat(AndroidPushPayload.routingData(source)).isEmpty();
    }

    @Test
    void validatesOptionalInstallationIdAndKeepsOldRequestCompatible() throws Exception {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var legacy = new ObjectMapper().readValue("""
                    {"platform":"ANDROID","token":"native-token"}
                    """, RegisterDeviceRequest.class);
            assertThat(validator.validate(legacy)).isEmpty();
            assertThat(validator.validate(new RegisterDeviceRequest("token", "android", "bad-id"))).hasSize(1);
            assertThat(validator.validate(new RegisterDeviceRequest("   ", "android", null))).hasSize(1);
        }
    }

    @Test
    void disabledFirebaseDoesNotTouchStorage() {
        var devices = mock(com.searchjob.notification.repository.NotificationDeviceRepository.class);
        var deliveries = mock(com.searchjob.notification.repository.PushDeliveryRepository.class);
        var service = new PushNotificationDeliveryService(deliveries, devices, null, null, mock(ObjectProvider.class));
        service.enqueue(new Notification(), "evt");
        service.dispatchDue();
        verifyNoInteractions(devices, deliveries);
    }
}
