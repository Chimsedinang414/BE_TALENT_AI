package com.searchjob.chat.application.config;

import java.time.Duration;

/**
 * Immutable business policy settings injected into the application service.
 */
public record ChatPolicySettings(
        Duration activeRetention,
        Duration closedRetention,
        int maxPendingRecruiterMessages
) {
    public static ChatPolicySettings defaults() {
        return new ChatPolicySettings(Duration.ofDays(90), Duration.ofDays(7), 3);
    }
}
