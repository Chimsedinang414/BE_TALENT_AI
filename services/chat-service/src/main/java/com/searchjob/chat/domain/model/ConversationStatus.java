package com.searchjob.chat.domain.model;

/**
 * Lifecycle state of a 1-on-1 recruitment conversation.
 */
public enum ConversationStatus {
    /** Recruiter initiated; candidate has not yet replied. */
    PENDING_REPLY,
    /** Candidate replied; two-way messaging is active. */
    ACTIVE,
    /** Application ended (rejected/withdrawn); read-only until TTL purge. */
    CLOSED
}
