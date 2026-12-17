package com.searchjob.chat.domain.model;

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
    /**
     * Returns true when the application is withdrawn; rejection does not revoke company contact.
     * Note: "hired" deliberately remains open for onboarding communication per business rules.
     */
    public boolean isClosedForChat() {
        return status != null && "withdrawn".equalsIgnoreCase(status.trim());
    }
}
