package com.searchjob.chat.domain.model;

import java.util.Set;

/**
 * Verified application metadata fetched when a recruiter initiates a conversation.
 */
public record ApplicationContext(
        String applicationId,
        String jobId,
        String companyId,
        String candidateId,
        String status,
        ConversationSnapshot snapshot
) {
    private static final Set<String> CLOSED_STATUSES = Set.of("rejected", "withdrawn");

    /**
     * Returns true when the application is already closed (rejected or withdrawn).
     * Note: "hired" deliberately remains open for onboarding communication per business rules.
     */
    public boolean isClosedForChat() {
        return status != null && CLOSED_STATUSES.contains(status.trim().toLowerCase());
    }
}
