package com.searchjob.chat.adapter.in.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.model.JobContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.ConversationSnapshot;
import com.searchjob.chat.domain.model.ConversationStatus;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.LastMessagePreview;
import com.searchjob.chat.domain.model.MessageType;
import com.searchjob.chat.domain.model.ReportReason;
import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ConversationView;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ReportResult;
import com.searchjob.chat.domain.port.in.ConversationUseCase.StartConversationResult;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/**
 * REST request and response DTOs strictly matching {@code contracts/chat.openapi.yaml}.
 */
public final class ChatWebDtos {

    private ChatWebDtos() {
    }

    public record StartConversationRequest(
            @NotBlank(message = "applicationId không được để trống")
            String applicationId,
            @NotBlank(message = "clientMessageId không được để trống")
            @Size(max = 64, message = "clientMessageId tối đa 64 ký tự")
            String clientMessageId,
            @NotBlank(message = "Nội dung tin nhắn không được để trống")
            @Size(max = 2000, message = "Tin nhắn tối đa 2000 ký tự")
            String content
    ) {}

    public record SendMessageRequest(
            @NotBlank(message = "clientMessageId không được để trống")
            @Size(max = 64, message = "clientMessageId tối đa 64 ký tự")
            String clientMessageId,
            @NotBlank(message = "Nội dung tin nhắn không được để trống")
            @Size(max = 2000, message = "Tin nhắn tối đa 2000 ký tự")
            String content
    ) {}

    public record EditMessageRequest(
            @NotBlank(message = "Nội dung tin nhắn không được để trống")
            @Size(max = 2000, message = "Tin nhắn tối đa 2000 ký tự")
            String content
    ) {}

    public record MarkReadRequest(
            @NotBlank(message = "lastReadMessageId không được để trống")
            @Size(max = 64, message = "lastReadMessageId tối đa 64 ký tự")
            String lastReadMessageId
    ) {}

    public record ReportConversationRequest(
            @NotNull(message = "Vui lòng chọn lý do báo cáo")
            ReportReason reason,
            @NotBlank(message = "Mô tả báo cáo không được để trống")
            @Size(min = 10, max = 2000, message = "Mô tả báo cáo cần từ 10 đến 2000 ký tự")
            String description
    ) {}

    public record TypingPayload(
            @NotBlank String conversationId,
            boolean isTyping
    ) {}

    public record ConversationResponse(
            String id,
            String applicationId,
            String jobId,
            List<JobContext> contexts,
            String viewerId,
            String companyId,
            String recruiterId,
            String candidateId,
            ConversationSnapshot snapshot,
            ConversationStatus status,
            boolean blockedByCandidate,
            boolean partnerOnline,
            int unreadCount,
            String myLastReadMessageId,
            String partnerLastReadMessageId,
            int pendingReplyRemaining,
            LastMessagePreview lastMessage,
            Instant closedAt,
            Instant createdAt,
            Instant updatedAt,
            Instant expireAt
    ) {
        public static ConversationResponse from(ConversationView view, String viewerId) {
            Conversation c = view.conversation();
            return new ConversationResponse(
                    c.id(),
                    c.applicationId(),
                    c.jobId(),
                    c.contexts(),
                    viewerId,
                    c.companyId(),
                    c.recruiterId(),
                    c.candidateId(),
                    c.snapshot(),
                    c.status(),
                    view.blockedByCandidate(),
                    view.partnerOnline(),
                    c.unreadCountFor(viewerId),
                    c.lastReadMessageIdFor(viewerId),
                    c.partnerLastReadMessageIdFor(viewerId),
                    c.pendingReplyRemaining(view.maxPendingMessages()),
                    c.lastMessage(),
                    c.closedAt(),
                    c.createdAt(),
                    c.updatedAt(),
                    c.expireAt());
        }
    }

    public record MessageResponse(
            String id,
            String conversationId,
            String senderId,
            String clientMessageId,
            MessageType type,
            String content,
            Instant createdAt,
            boolean edited,
            Instant editedAt,
            boolean deleted,
            Instant deletedAt,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            InterviewUpdate interview,
            @JsonInclude(JsonInclude.Include.NON_NULL) JobContext context,
            @JsonInclude(JsonInclude.Include.NON_NULL) AttachedJob attachedJob
    ) {
        public static MessageResponse from(ChatMessage msg) {
            return new MessageResponse(
                    msg.id(),
                    msg.conversationId(),
                    msg.senderId(),
                    msg.clientMessageId(),
                    msg.type(),
                    msg.content(),
                    msg.createdAt(),
                    msg.isEdited(),
                    msg.editedAt(),
                    msg.isDeleted(),
                    msg.deletedAt(),
                    msg.interview(), msg.context(), msg.attachedJob());
        }
    }

    public record StartConversationResponse(
            ConversationResponse conversation,
            MessageResponse message
    ) {
        public static StartConversationResponse from(StartConversationResult result, String viewerId) {
            return new StartConversationResponse(
                    ConversationResponse.from(result.conversation(), viewerId),
                    MessageResponse.from(result.message()));
        }
    }

    public record ConversationPageResponse(
            List<ConversationResponse> items,
            String nextCursor,
            boolean hasMore
    ) {
        public static ConversationPageResponse from(CursorPage<ConversationView> page, String viewerId) {
            List<ConversationResponse> mapped = page.items().stream()
                    .map(view -> ConversationResponse.from(view, viewerId))
                    .toList();
            return new ConversationPageResponse(mapped, page.nextCursor(), page.hasMore());
        }
    }

    public record MessagePageResponse(
            List<MessageResponse> items,
            String nextCursor,
            boolean hasMore
    ) {
        public static MessagePageResponse from(CursorPage<ChatMessage> page) {
            return new MessagePageResponse(
                    page.items().stream().map(MessageResponse::from).toList(),
                    page.nextCursor(),
                    page.hasMore());
        }
    }

    public record UnreadCountResponse(
            int unreadConversations,
            int totalUnreadMessages
    ) {
        public static UnreadCountResponse from(UnreadSummary summary) {
            return new UnreadCountResponse(summary.unreadConversations(), summary.totalUnreadMessages());
        }
    }

    public record ReportConversationResponse(
            boolean blocked,
            boolean forwardedToModeration,
            String reportId,
            String conversationId,
            String companyId
    ) {
        public static ReportConversationResponse from(ReportResult result) {
            return new ReportConversationResponse(
                    result.blocked(),
                    result.forwardedToModeration(),
                    result.reportId(),
                    result.conversationId(),
                    result.companyId());
        }
    }
}
