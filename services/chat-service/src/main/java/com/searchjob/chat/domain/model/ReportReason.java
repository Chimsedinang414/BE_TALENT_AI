package com.searchjob.chat.domain.model;

/**
 * Violation categories aligned with company-service moderation ReportReason.
 */
public enum ReportReason {
    FRAUD,
    SPAM,
    FAKE_INFO,
    SALARY_SCAM,
    INAPPROPRIATE_CONTENT,
    HATE_SPEECH,
    OTHER
}
