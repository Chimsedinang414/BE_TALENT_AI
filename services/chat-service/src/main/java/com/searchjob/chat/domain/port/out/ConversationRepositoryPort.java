package com.searchjob.chat.domain.port.out;

import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.UnreadSummary;

import java.util.Optional;

/**
 * Outbound persistence port for conversations.
 */
public interface ConversationRepositoryPort {

    Conversation save(Conversation conversation);

    boolean recordInterviewMessage(ChatMessage message, boolean candidateResponse);

    Optional<Conversation> findById(String conversationId);

    Optional<Conversation> findByPair(String companyId, String candidateId);

    Optional<Conversation> findByApplicationId(String applicationId);

    CursorPage<Conversation> findInboxByUser(String userId, String companyId, String cursor, int limit);

    UnreadSummary countUnreadByUser(String userId, String companyId);
}
