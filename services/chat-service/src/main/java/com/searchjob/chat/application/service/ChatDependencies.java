package com.searchjob.chat.application.service;

import com.searchjob.chat.domain.port.out.ApplicationVerificationPort;
import com.searchjob.chat.domain.port.out.CompanyScopePort;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import com.searchjob.chat.domain.port.out.CompanyReportPort;
import com.searchjob.chat.domain.port.out.ConversationRepositoryPort;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort;
import com.searchjob.chat.domain.port.out.OfflinePushNotificationPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort;

/**
 * Cohesive grouping of outbound ports required by {@link ChatApplicationService}.
 */
public record ChatDependencies(
        ConversationRepositoryPort conversations,
        MessageRepositoryPort messages,
        ChatBlockRepositoryPort blocks,
        ApplicationVerificationPort applicationVerifier,
        CompanyReportPort companyReporter,
        RealtimeChatPort realtime,
        OfflinePushNotificationPort offlinePush,
        ChatRateLimitPort rateLimiter,
        CompanyScopePort scope
) {
}
