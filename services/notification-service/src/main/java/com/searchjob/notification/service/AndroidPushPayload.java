package com.searchjob.notification.service;

import com.google.firebase.messaging.Message;
import com.searchjob.notification.entity.Notification;
import com.searchjob.notification.entity.PushDelivery;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class AndroidPushPayload {
    private static final List<String> ROUTING_IDS = List.of("applicationId", "jobId", "interviewId", "conversationId");
    private static final Pattern CHAT_PATH = Pattern.compile("^/chat/([a-zA-Z0-9_-]{1,128})$");

    private AndroidPushPayload() {}

    static Map<String, String> routingData(Notification notification) {
        Map<String, String> result = new LinkedHashMap<>();
        if (notification.metadata != null) {
            for (String key : ROUTING_IDS) {
                Object value = notification.metadata.get(key);
                if (value instanceof String id && id.matches("[a-zA-Z0-9_-]{1,128}")) result.put(key, id);
            }
        }
        // Existing chat commands carry the conversation ID only in the action URL.
        if ("chat_message".equals(notification.type) && notification.actionUrl != null) {
            var match = CHAT_PATH.matcher(notification.actionUrl);
            if (match.matches()) result.putIfAbsent("conversationId", match.group(1));
        }
        return result;
    }

    static Message build(PushDelivery delivery, String token) {
        var message = Message.builder().setToken(token)
                .setNotification(com.google.firebase.messaging.Notification.builder()
                        .setTitle(preview(delivery.subject, 96))
                        .setBody(preview(delivery.body, 320)).build())
                .putData("notificationId", delivery.notificationId)
                .putData("type", delivery.type == null ? "system" : delivery.type)
                .putData("actionUrl", delivery.actionUrl == null ? "" : delivery.actionUrl);
        if (delivery.data != null) message.putAllData(delivery.data);
        return message.build();
    }

    // Keep large feedback in the in-app notification. Never split a surrogate pair.
    private static String preview(String text, int limit) {
        if (text == null) return "";
        if (text.codePointCount(0, text.length()) <= limit) return text;
        return text.substring(0, text.offsetByCodePoints(0, limit - 1)) + "…";
    }
}
