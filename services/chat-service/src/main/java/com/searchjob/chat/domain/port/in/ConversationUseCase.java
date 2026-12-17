package com.searchjob.chat.domain.port.in;

import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.ReportReason;
import com.searchjob.chat.domain.model.UnreadSummary;

/**
 * Primary inbound port for 1-on-1 recruitment chat operations.
 */
public interface ConversationUseCase {

    StartConversationResult startConversation(StartConversationCommand command);

    ConversationView getConversation(String userId, String conversationId);

    CursorPage<ConversationView> listConversations(ListConversationsQuery query);

    UnreadSummary getUnreadSummary(String userId);

    ChatMessage sendMessage(SendMessageCommand command);

    ChatMessage editMessage(EditMessageCommand command);

    ChatMessage deleteMessage(DeleteMessageCommand command);

    record InterviewEvent(String applicationId, String companyId, String jobId, String recruiterId,
                          String candidateId, String jobTitle, InterviewUpdate update) {}

    void postInterviewUpdate(InterviewEvent event);

    CursorPage<ChatMessage> listMessages(ListMessagesQuery query);

    ConversationView markRead(MarkReadCommand command);

    ConversationView blockRecruiter(String candidateId, String conversationId);

    ConversationView unblockRecruiter(String candidateId, String conversationId);

    ReportResult reportRecruiter(ReportRecruiterCommand command);

    void withdrawApplication(String applicationId);

    void linkApplication(String companyId, String candidateId, com.searchjob.chat.domain.model.JobContext context);

    void dispatchTypingIndicator(TypingCommand command);

    record StartConversationCommand(
            String recruiterId,
            boolean hasRecruiterRole,
            String bearerToken,
            String applicationId,
            String clientMessageId,
            String content,
            String correlationId
    ) {}

    record SendMessageCommand(
            String senderId,
            String conversationId,
            String clientMessageId,
            String content
    ) {}

    record EditMessageCommand(
            String actorId,
            String conversationId,
            String messageId,
            String content
    ) {}

    record DeleteMessageCommand(
            String actorId,
            String conversationId,
            String messageId
    ) {}

    record ListConversationsQuery(
            String userId,
            String cursor,
            int limit
    ) {}

    record ListMessagesQuery(
            String userId,
            String conversationId,
            String beforeMessageId,
            String afterMessageId,
            int limit
    ) {}

    record MarkReadCommand(
            String userId,
            String conversationId,
            String lastReadMessageId
    ) {}

    record ReportRecruiterCommand(
            String candidateId,
            String bearerToken,
            String conversationId,
            ReportReason reason,
            String description,
            String correlationId
    ) {}

    record TypingCommand(
            String senderId,
            String conversationId,
            boolean isTyping
    ) {}

    record ConversationView(
            Conversation conversation,
            boolean blockedByCandidate,
            boolean partnerOnline,
            int maxPendingMessages
    ) {}

    record StartConversationResult(
            ConversationView conversation,
            ChatMessage message
    ) {}

    record ReportResult(
            boolean blocked,
            boolean forwardedToModeration,
            String reportId,
            String conversationId,
            String companyId
    ) {}
}
