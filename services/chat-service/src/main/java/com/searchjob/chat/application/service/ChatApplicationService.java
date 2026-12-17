package com.searchjob.chat.application.service;

import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.application.support.MessageContentSanitizer;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.ConversationStatus;
import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.LastMessagePreview;
import com.searchjob.chat.domain.model.MessageType;
import com.searchjob.chat.domain.model.TimeOrderedIdGenerator;
import com.searchjob.chat.domain.model.UnreadSummary;
import com.searchjob.chat.domain.port.in.ConversationUseCase;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import com.searchjob.chat.domain.port.out.CompanyReportPort.CompanyReportSubmission;
import com.searchjob.chat.domain.port.out.CompanyReportPort.SubmissionResult;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort.PersistMessageResult;
import com.searchjob.chat.domain.port.out.OfflinePushNotificationPort.OfflinePushRequest;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeChatEvent;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeMessagePayload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Application use-case orchestrator for 1-on-1 recruiter-candidate chat.
 * Security invariant: never logs message text (PII) and exposes zero admin read paths.
 */
public class ChatApplicationService implements ConversationUseCase {

    private static final Logger log = LoggerFactory.getLogger(ChatApplicationService.class);
    private static final int DEFAULT_CONVERSATION_LIMIT = 20;
    private static final int MAX_CONVERSATION_LIMIT = 50;
    private static final int DEFAULT_MESSAGE_LIMIT = 30;
    private static final int MAX_MESSAGE_LIMIT = 100;

    private final ChatDependencies ports;
    private final ChatPolicySettings policy;
    private final Clock clock;

    public ChatApplicationService(ChatDependencies ports, ChatPolicySettings policy, Clock clock) {
        this.ports = ports;
        this.policy = policy;
        this.clock = clock;
    }

    @Override
    public StartConversationResult startConversation(StartConversationCommand command) {
        if (!command.hasRecruiterRole()) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Chỉ nhà tuyển dụng mới được bắt đầu cuộc hội thoại sau khi ứng viên nộp đơn");
        }
        String sanitizedContent = MessageContentSanitizer.sanitizeMessageContent(command.content());
        String clientMsgId = MessageContentSanitizer.validateClientMessageId(command.clientMessageId());
        ports.rateLimiter().checkSendAllowed(command.recruiterId());

        Conversation conversation = ports.conversations()
                .findByApplicationId(command.applicationId())
                .orElseGet(() -> createVerifiedConversation(command));

        ChatMessage message = appendAndFanoutMessage(conversation, command.recruiterId(), clientMsgId, sanitizedContent);
        Conversation refreshed = requireConversation(conversation.id());
        return new StartConversationResult(toSingleView(refreshed, command.recruiterId()), message);
    }

    @Override
    public ConversationView getConversation(String userId, String conversationId) {
        Conversation conversation = requireConversation(conversationId);
        conversation.requireParticipant(userId);
        return toSingleView(conversation, userId);
    }

    @Override
    public CursorPage<ConversationView> listConversations(ListConversationsQuery query) {
        int safeLimit = clamp(query.limit(), DEFAULT_CONVERSATION_LIMIT, MAX_CONVERSATION_LIMIT);
        CursorPage<Conversation> page = ports.conversations().findInboxByUser(query.userId(), query.cursor(), safeLimit);
        if (page.items().isEmpty()) {
            return new CursorPage<>(List.of(), null, false);
        }

        List<String> partnerIds = page.items().stream()
                .map(conv -> conv.partnerOf(query.userId()))
                .distinct()
                .toList();
        Set<String> onlineUsers = ports.realtime().findOnlineUsers(partnerIds);
        Set<String> blockedPairs = ports.blocks().findBlockedPairs(query.userId(), partnerIds);

        List<ConversationView> views = page.items().stream()
                .map(conv -> new ConversationView(
                        conv,
                        blockedPairs.contains(ChatBlockRepositoryPort.pairKey(conv.candidateId(), conv.recruiterId())),
                        onlineUsers.contains(conv.partnerOf(query.userId())),
                        policy.maxPendingRecruiterMessages()))
                .toList();
        return new CursorPage<>(views, page.nextCursor(), page.hasMore());
    }

    @Override
    public UnreadSummary getUnreadSummary(String userId) {
        return ports.conversations().countUnreadByUser(userId);
    }

    @Override
    public void postInterviewUpdate(InterviewEvent event) {
        Conversation chat = ports.conversations().findByApplicationId(event.applicationId()).orElse(null);
        Instant now = clock.instant();
        if (chat == null || chat.status() == ConversationStatus.CLOSED || !chat.expireAt().isAfter(now)
                || !chat.companyId().equals(event.companyId()) || !chat.jobId().equals(event.jobId())
                || !chat.recruiterId().equals(event.recruiterId()) || !chat.candidateId().equals(event.candidateId())
                || ports.blocks().isBlocked(chat.candidateId(), chat.recruiterId())) {
            return;
        }

        InterviewUpdate update = event.update();
        String key = "iv:" + update.interviewId() + ":" + update.version();
        ChatMessage message = new ChatMessage(TimeOrderedIdGenerator.nextId(), chat.id(), "system", key,
                MessageType.SYSTEM, interviewText(update), now, now.plus(policy.activeRetention()), update);
        ChatMessage stored = ports.messages().saveIdempotent(message).message();
        boolean response = update.eventType().equals("interview.responded");
        if (!ports.conversations().recordInterviewMessage(stored, response)) return;

        var live = new RealtimeChatEvent("MESSAGE_CREATED", chat.id(),
                Map.of("message", RealtimeMessagePayload.from(stored), "conversationStatus", chat.status().name()), now);
        ports.realtime().publishEventToUser(chat.recruiterId(), live);
        ports.realtime().publishEventToUser(chat.candidateId(), live);
    }

    private static String interviewText(InterviewUpdate update) {
        String title = switch (update.eventType()) {
            case "interview.invited" -> "Lời mời phỏng vấn";
            case "interview.cancelled" -> "Đã hủy lịch phỏng vấn";
            case "interview.responded" -> update.status().equals("accepted")
                    ? "Ứng viên đã xác nhận lịch phỏng vấn" : "Ứng viên đã từ chối lịch phỏng vấn";
            default -> "Đã cập nhật lịch phỏng vấn";
        };
        var format = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of(update.timezone()));
        return title + " · " + format.format(update.startTime()) + " – " + format.format(update.endTime())
                + " (" + update.timezone() + ")" + (update.mode().equals("online") ? " · Trực tuyến" : " · Trực tiếp");
    }

    @Override
    public ChatMessage sendMessage(SendMessageCommand command) {
        String sanitizedContent = MessageContentSanitizer.sanitizeMessageContent(command.content());
        String clientMsgId = MessageContentSanitizer.validateClientMessageId(command.clientMessageId());
        ports.rateLimiter().checkSendAllowed(command.senderId());

        Conversation conversation = requireConversation(command.conversationId());
        return appendAndFanoutMessage(conversation, command.senderId(), clientMsgId, sanitizedContent);
    }

    @Override
    public ChatMessage editMessage(EditMessageCommand command) {
        String sanitizedContent = MessageContentSanitizer.sanitizeMessageContent(command.content());
        ports.rateLimiter().checkSendAllowed(command.actorId());

        Conversation conversation = requireModifiableConversation(command.actorId(), command.conversationId());
        ChatMessage existing = requireOwnedTextMessage(command.actorId(), conversation.id(), command.messageId());
        if (existing.isDeleted()) {
            throw new ChatDomainException(ChatErrorCode.MESSAGE_NOT_MODIFIABLE,
                    "Tin nhắn đã được thu hồi, không thể chỉnh sửa");
        }

        Instant now = clock.instant();
        if (now.isAfter(existing.createdAt().plus(policy.messageEditWindow()))) {
            throw new ChatDomainException(ChatErrorCode.MESSAGE_EDIT_WINDOW_EXPIRED,
                    "Đã quá thời hạn chỉnh sửa tin nhắn");
        }
        if (sanitizedContent.equals(existing.content())) {
            return existing;
        }

        ChatMessage updated = ports.messages()
                .updateContent(conversation.id(), existing.id(), command.actorId(), sanitizedContent, now)
                .orElseThrow(() -> new ChatDomainException(ChatErrorCode.MESSAGE_NOT_MODIFIABLE,
                        "Không thể chỉnh sửa tin nhắn này"));

        syncLastMessageAndFanout(conversation, updated, "MESSAGE_UPDATED", now);
        log.info("event=chat_message_edited conversationId={} messageId={}", conversation.id(), updated.id());
        return updated;
    }

    @Override
    public ChatMessage deleteMessage(DeleteMessageCommand command) {
        Conversation conversation = requireModifiableConversation(command.actorId(), command.conversationId());
        ChatMessage existing = requireOwnedTextMessage(command.actorId(), conversation.id(), command.messageId());
        if (existing.isDeleted()) {
            return existing;
        }

        Instant now = clock.instant();
        ChatMessage deleted = ports.messages()
                .markDeleted(conversation.id(), existing.id(), command.actorId(), now)
                .orElseGet(() -> ports.messages()
                        .findByIdAndConversationId(existing.id(), conversation.id())
                        .filter(ChatMessage::isDeleted)
                        .orElseThrow(() -> new ChatDomainException(ChatErrorCode.MESSAGE_NOT_MODIFIABLE,
                                "Không thể thu hồi tin nhắn này")));

        syncLastMessageAndFanout(conversation, deleted, "MESSAGE_DELETED", now);
        log.info("event=chat_message_deleted conversationId={} messageId={}", conversation.id(), deleted.id());
        return deleted;
    }

    @Override
    public CursorPage<ChatMessage> listMessages(ListMessagesQuery query) {
        if (hasText(query.beforeMessageId()) && hasText(query.afterMessageId())) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED,
                    "Chỉ được truyền một trong hai tham số before hoặc after");
        }
        Conversation conversation = requireConversation(query.conversationId());
        conversation.requireParticipant(query.userId());

        int safeLimit = clamp(query.limit(), DEFAULT_MESSAGE_LIMIT, MAX_MESSAGE_LIMIT);
        if (hasText(query.afterMessageId())) {
            return ports.messages().findAfter(conversation.id(), query.afterMessageId().trim(), safeLimit);
        }
        String before = hasText(query.beforeMessageId()) ? query.beforeMessageId().trim() : null;
        return ports.messages().findBefore(conversation.id(), before, safeLimit);
    }

    @Override
    public ConversationView markRead(MarkReadCommand command) {
        Conversation conversation = requireConversation(command.conversationId());
        conversation.requireParticipant(command.userId());

        ports.messages().findByIdAndConversationId(command.lastReadMessageId(), conversation.id())
                .orElseThrow(() -> new ChatDomainException(ChatErrorCode.VALIDATION_FAILED,
                        "lastReadMessageId không thuộc hội thoại này"));

        if (conversation.markRead(command.userId(), command.lastReadMessageId())) {
            ports.conversations().save(conversation);
            String partnerId = conversation.partnerOf(command.userId());
            ports.realtime().publishEventToUser(partnerId, new RealtimeChatEvent(
                    "READ_RECEIPT",
                    conversation.id(),
                    Map.of("readerId", command.userId(), "lastReadMessageId", command.lastReadMessageId()),
                    clock.instant()));
        }
        return toSingleView(conversation, command.userId());
    }

    @Override
    public ConversationView blockRecruiter(String candidateId, String conversationId) {
        Conversation conversation = requireCandidateParticipant(candidateId, conversationId);
        ports.blocks().block(candidateId, conversation.recruiterId(), clock.instant());
        log.info("event=chat_recruiter_blocked conversationId={} candidateId={} recruiterId={}",
                conversation.id(), candidateId, conversation.recruiterId());
        publishBlockState(conversation, true);
        return toSingleView(conversation, candidateId);
    }

    @Override
    public ConversationView unblockRecruiter(String candidateId, String conversationId) {
        Conversation conversation = requireCandidateParticipant(candidateId, conversationId);
        ports.blocks().unblock(candidateId, conversation.recruiterId());
        log.info("event=chat_recruiter_unblocked conversationId={} candidateId={} recruiterId={}",
                conversation.id(), candidateId, conversation.recruiterId());
        publishBlockState(conversation, false);
        return toSingleView(conversation, candidateId);
    }

    @Override
    public ReportResult reportRecruiter(ReportRecruiterCommand command) {
        Conversation conversation = requireCandidateParticipant(command.candidateId(), command.conversationId());
        String cleanNote = MessageContentSanitizer.sanitizeReportNote(command.description());

        ports.blocks().block(command.candidateId(), conversation.recruiterId(), clock.instant());
        publishBlockState(conversation, true);

        // Zero-Admin-Access privacy guarantee: only statistical metadata & candidate's own note are forwarded.
        String metadataSummary = String.format(
                "%s [ChatMetadata: applicationId=%s, jobId=%s, recruiterMessageCount=%d]",
                cleanNote,
                conversation.applicationId(),
                conversation.jobId(),
                conversation.totalRecruiterMessages());

        SubmissionResult result = ports.companyReporter().submitCompanyReport(new CompanyReportSubmission(
                command.bearerToken(),
                conversation.companyId(),
                conversation.snapshot().companyName(),
                command.reason(),
                metadataSummary,
                command.correlationId()));

        log.info("event=chat_recruiter_reported conversationId={} companyId={} reason={} forwarded={}",
                conversation.id(), conversation.companyId(), command.reason(), result.forwarded());
        return new ReportResult(true, result.forwarded(), result.reportId(), conversation.id(), conversation.companyId());
    }

    @Override
    public void closeConversationByApplicationId(String applicationId) {
        ports.conversations().findByApplicationId(applicationId).ifPresent(conversation -> {
            Instant now = clock.instant();
            if (!conversation.closeOnApplicationEnded(now, policy.closedRetention())) {
                return;
            }
            ports.conversations().save(conversation);
            ports.messages().shortenExpirationByConversationId(conversation.id(), conversation.expireAt());

            RealtimeChatEvent closedEvent = new RealtimeChatEvent(
                    "CONVERSATION_CLOSED",
                    conversation.id(),
                    Map.of("status", conversation.status().name(),
                            "closedAt", now.toString(),
                            "expireAt", conversation.expireAt().toString()),
                    now);
            ports.realtime().publishEventToUser(conversation.recruiterId(), closedEvent);
            ports.realtime().publishEventToUser(conversation.candidateId(), closedEvent);
            log.info("event=chat_conversation_closed conversationId={} applicationId={} expireAt={}",
                    conversation.id(), applicationId, conversation.expireAt());
        });
    }

    @Override
    public void dispatchTypingIndicator(TypingCommand command) {
        Conversation conversation = requireConversation(command.conversationId());
        conversation.requireParticipant(command.senderId());
        if (conversation.status().name().equals("CLOSED")) {
            return;
        }
        if (ports.blocks().isBlocked(conversation.candidateId(), conversation.recruiterId())) {
            return;
        }
        String partnerId = conversation.partnerOf(command.senderId());
        ports.realtime().publishEventToUser(partnerId, new RealtimeChatEvent(
                "TYPING",
                conversation.id(),
                Map.of("senderId", command.senderId(), "isTyping", command.isTyping()),
                clock.instant()));
    }

    private Conversation createVerifiedConversation(StartConversationCommand command) {
        ApplicationContext appContext = ports.applicationVerifier()
                .verifyForRecruiter(command.applicationId(), command.bearerToken(), command.correlationId());
        if (appContext.isClosedForChat()) {
            throw new ChatDomainException(ChatErrorCode.APPLICATION_CLOSED,
                    "Đơn ứng tuyển đã đóng hoặc bị rút, không thể bắt đầu hội thoại");
        }
        Conversation draft = Conversation.initiate(
                appContext, command.recruiterId(), clock.instant(), policy.activeRetention());
        try {
            return ports.conversations().save(draft);
        } catch (DuplicateKeyException race) {
            return ports.conversations().findByApplicationId(command.applicationId())
                    .orElseThrow(() -> race);
        }
    }

    private ChatMessage appendAndFanoutMessage(
            Conversation conversation,
            String senderId,
            String clientMsgId,
            String sanitizedContent) {
        boolean isBlocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.recruiterId());
        conversation.validateCanSendMessage(senderId, isBlocked, policy.maxPendingRecruiterMessages());

        Instant now = clock.instant();
        Instant expireAt = now.plus(policy.activeRetention());
        ChatMessage candidateMsg = ChatMessage.createText(
                conversation.id(), senderId, clientMsgId, sanitizedContent, now, expireAt);

        PersistMessageResult persisted = ports.messages().saveIdempotent(candidateMsg);
        if (!persisted.newlyCreated()) {
            return persisted.message();
        }

        conversation.applyNewMessage(persisted.message(), now, policy.activeRetention());
        ports.conversations().save(conversation);

        String recipientId = conversation.partnerOf(senderId);
        RealtimeChatEvent newMsgEvent = new RealtimeChatEvent(
                "MESSAGE_CREATED",
                conversation.id(),
                Map.of(
                        "message", RealtimeMessagePayload.from(persisted.message()),
                        "conversationStatus", conversation.status().name()),
                now);
        ports.realtime().publishEventToUser(recipientId, newMsgEvent);

        if (!ports.realtime().isUserOnline(recipientId)) {
            String senderName = conversation.isRecruiter(senderId)
                    ? conversation.snapshot().companyName()
                    : conversation.snapshot().candidateName();
            ports.offlinePush().notifyOfflineRecipientIfAllowed(new OfflinePushRequest(
                    recipientId, conversation.id(), persisted.message().id(),
                    senderName, conversation.snapshot().jobTitle()));
        }

        log.info("event=chat_message_sent conversationId={} messageId={} status={}",
                conversation.id(), persisted.message().id(), conversation.status());
        return persisted.message();
    }

    private void publishBlockState(Conversation conversation, boolean blocked) {
        Instant now = clock.instant();
        ports.realtime().publishEventToUser(conversation.recruiterId(), new RealtimeChatEvent(
                "BLOCK_STATE_CHANGED",
                conversation.id(),
                Map.of("blockedByCandidate", blocked),
                now));
    }

    private Conversation requireModifiableConversation(String actorId, String conversationId) {
        Conversation conversation = requireConversation(conversationId);
        boolean isBlocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.recruiterId());
        conversation.validateCanModifyMessage(actorId, isBlocked);
        return conversation;
    }

    private ChatMessage requireOwnedTextMessage(String actorId, String conversationId, String messageId) {
        ChatMessage message = ports.messages()
                .findByIdAndConversationId(messageId, conversationId)
                .orElseThrow(() -> new ChatDomainException(ChatErrorCode.MESSAGE_NOT_FOUND,
                        "Không tìm thấy tin nhắn trong hội thoại"));
        if (!message.senderId().equals(actorId)) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Bạn chỉ có thể chỉnh sửa hoặc thu hồi tin nhắn của chính mình");
        }
        if (message.type() != MessageType.TEXT) {
            throw new ChatDomainException(ChatErrorCode.MESSAGE_NOT_MODIFIABLE,
                    "Không thể chỉnh sửa hoặc thu hồi tin nhắn hệ thống");
        }
        return message;
    }

    private void syncLastMessageAndFanout(
            Conversation conversation,
            ChatMessage updatedMessage,
            String eventType,
            Instant now) {
        if (conversation.syncLastMessagePreview(updatedMessage)) {
            ports.conversations().updateLastMessagePreviewIfMatch(
                    conversation.id(),
                    updatedMessage.id(),
                    LastMessagePreview.previewTextOf(updatedMessage));
        }
        RealtimeChatEvent liveEvent = new RealtimeChatEvent(
                eventType,
                conversation.id(),
                Map.of("message", RealtimeMessagePayload.from(updatedMessage)),
                now);
        ports.realtime().publishEventToUser(conversation.recruiterId(), liveEvent);
        ports.realtime().publishEventToUser(conversation.candidateId(), liveEvent);
    }

    private Conversation requireCandidateParticipant(String userId, String conversationId) {
        Conversation conversation = requireConversation(conversationId);
        if (!conversation.isCandidate(userId)) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Chỉ ứng viên trong hội thoại này mới có quyền thực hiện thao tác");
        }
        return conversation;
    }

    private Conversation requireConversation(String conversationId) {
        return ports.conversations().findById(conversationId)
                .orElseThrow(() -> new ChatDomainException(ChatErrorCode.CONVERSATION_NOT_FOUND,
                        "Không tìm thấy hội thoại"));
    }

    private ConversationView toSingleView(Conversation conversation, String viewerId) {
        boolean blocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.recruiterId());
        boolean partnerOnline = ports.realtime().isUserOnline(conversation.partnerOf(viewerId));
        return new ConversationView(conversation, blocked, partnerOnline, policy.maxPendingRecruiterMessages());
    }

    private static int clamp(int value, int defaultVal, int maxVal) {
        if (value <= 0) {
            return defaultVal;
        }
        return Math.min(value, maxVal);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
