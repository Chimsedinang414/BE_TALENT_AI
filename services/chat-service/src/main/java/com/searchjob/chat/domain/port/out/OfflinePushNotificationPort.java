package com.searchjob.chat.domain.port.out;

/**
 * Outbound port to trigger debounced FCM/In-App push notification when the chat recipient is offline.
 * Never sends email per business rules.
 */
public interface OfflinePushNotificationPort {

    void notifyOfflineRecipientIfAllowed(OfflinePushRequest request);

    record OfflinePushRequest(
            String recipientId,
            String conversationId,
            String messageId,
            String senderDisplayName,
            String jobTitle
    ) {}
}
