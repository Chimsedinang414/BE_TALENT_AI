package com.searchjob.chat.application.config;

import java.time.Duration;

/**
 * Immutable business policy settings injected into the application service.
 */
public record ChatPolicySettings(
        Duration activeRetention,
        int maxPendingRecruiterMessages,
        Duration messageEditWindow
) {
    public static final Duration DEFAULT_MESSAGE_EDIT_WINDOW = Duration.ofMinutes(15);

    public ChatPolicySettings(
            Duration activeRetention,
            int maxPendingRecruiterMessages) {
        this(activeRetention, maxPendingRecruiterMessages, DEFAULT_MESSAGE_EDIT_WINDOW);
    }

    public static ChatPolicySettings defaults() {
        return new ChatPolicySettings(
                Duration.ofDays(90),
                3,
                DEFAULT_MESSAGE_EDIT_WINDOW);
    }
}
