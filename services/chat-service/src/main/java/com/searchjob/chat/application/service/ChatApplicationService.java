package com.searchjob.chat.application.service;

import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.application.support.MessageContentSanitizer;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.port.out.BulkRequestPort;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.CursorPage;
import com.searchjob.chat.domain.model.ConversationStatus;
import com.searchjob.chat.domain.model.InterviewUpdate;
import com.searchjob.chat.domain.model.JobContext;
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
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.stream.Stream;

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

    // REST and Kafka can update the same aggregate concurrently on this instance.
    // Bounded stripes avoid retaining a lock for every historical company/candidate pair.
    private final ReentrantLock[] locks = Stream.generate(ReentrantLock::new).limit(256).toArray(ReentrantLock[]::new);

    private <T> T withPairLock(String company, String candidate, Supplier<T> action) {
        var lock = locks[Math.floorMod(Objects.hash(company, candidate), locks.length)];
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }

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

        ApplicationContext app = ports.applicationVerifier().verifyForRecruiter(
                command.applicationId(), command.bearerToken(), command.correlationId());
        if (!app.companyId().equals(ports.scope().companyFor(command.recruiterId()))) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Đơn ứng tuyển không thuộc doanh nghiệp");
        }
        if (app.isClosedForChat()) throw withdrawn();
        if (app.candidateId().equals(command.recruiterId())) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Không thể tự nhắn tin");
        }
        if (ports.blocks().isBlocked(app.candidateId(), app.companyId())) {
            throw new ChatDomainException(ChatErrorCode.CHAT_BLOCKED, "Hội thoại đang bị chặn");
        }
        return withPairLock(app.companyId(), app.candidateId(),
                () -> startVerified(command, app, clientMsgId, sanitizedContent));
    }

    private StartConversationResult startVerified(StartConversationCommand command, ApplicationContext app,
                                                   String clientMsgId, String sanitizedContent) {
        JobContext source = new JobContext(app.applicationId(), app.jobId(), app.snapshot().jobTitle());
        Conversation conversation = ports.conversations().findByPair(app.companyId(), app.candidateId())
                .orElseGet(() -> createVerifiedConversation(command, app));
        conversation.authorizeCompanyViewer(command.recruiterId(), app.companyId());
        if (conversation.withdrawn().contains(app.applicationId())) throw withdrawn();
        conversation.link(source);
        ChatMessage message = appendAndFanoutMessage(conversation, command.recruiterId(), clientMsgId, sanitizedContent, source);
        Conversation refreshed = requireConversation(conversation.id());
        refreshed.authorizeCompanyViewer(command.recruiterId(), app.companyId());
        return new StartConversationResult(toSingleView(refreshed, command.recruiterId()), message);
    }

    @Override
    public ConversationView getConversation(String userId, String conversationId) {
        Conversation conversation = requireConversation(conversationId);
        authorize(conversation, userId);
        return toSingleView(conversation, userId);
    }

    @Override
    public CursorPage<ConversationView> listConversations(ListConversationsQuery query) {
        int safeLimit = clamp(query.limit(), DEFAULT_CONVERSATION_LIMIT, MAX_CONVERSATION_LIMIT);
        String company = ports.scope().companyFor(query.userId());
        CursorPage<Conversation> page = ports.conversations().findInboxByUser(query.userId(), company, query.cursor(), safeLimit);
        if (company != null) page.items().forEach(c -> c.authorizeCompanyViewer(query.userId(), company));
        if (page.items().isEmpty()) {
            return new CursorPage<>(List.of(), null, false);
        }

        List<String> partnerIds = page.items().stream()
                .map(conv -> conv.partnerOf(query.userId()))
                .distinct()
                .toList();
        Set<String> onlineUsers = ports.realtime().findOnlineUsers(partnerIds);
        Set<String> blockedPairs = company == null
                ? ports.blocks().findBlockedPairs(query.userId(), page.items().stream().map(Conversation::companyId).toList())
                : ports.blocks().findBlockedPairs(company, partnerIds);

        List<ConversationView> views = page.items().stream()
                .map(conv -> new ConversationView(
                        conv,
                        blockedPairs.contains(ChatBlockRepositoryPort.pairKey(conv.candidateId(), conv.companyId())),
                        onlineUsers.contains(conv.partnerOf(query.userId())),
                        policy.maxPendingRecruiterMessages()))
                .toList();
        return new CursorPage<>(views, page.nextCursor(), page.hasMore());
    }

    @Override
    public UnreadSummary getUnreadSummary(String userId) {
        return ports.conversations().countUnreadByUser(userId, ports.scope().companyFor(userId));
    }

    @Override
    public void postInterviewUpdate(InterviewEvent event) {
        if (!hasText(event.applicationId()) || !hasText(event.jobId()) || !hasText(event.companyId())
                || !hasText(event.candidateId())) return;
        withPairLock(event.companyId(), event.candidateId(), () -> {
            recordInterviewUpdate(event);
            return null;
        });
    }

    private void recordInterviewUpdate(InterviewEvent event) {
        Conversation chat = ports.conversations().findByPair(event.companyId(), event.candidateId()).orElse(null);
        Instant now = clock.instant();
        if (chat == null || chat.status() == ConversationStatus.CLOSED || !chat.expireAt().isAfter(now)
                || !chat.recruiterId().equals(event.recruiterId()) || chat.withdrawn().contains(event.applicationId())
                || ports.blocks().isBlocked(chat.candidateId(), chat.companyId())) return;
        JobContext source = chat.context(event.applicationId());
        if (source == null) {
            source = new JobContext(event.applicationId(), event.jobId(), event.jobTitle());
            chat.link(source);
            ports.conversations().save(chat);
        } else if (!source.jobId().equals(event.jobId())) return;

        InterviewUpdate update = event.update();
        String key = "iv:" + update.interviewId() + ":" + update.version();
        ChatMessage message = new ChatMessage(TimeOrderedIdGenerator.nextId(), chat.id(), "system", key,
                MessageType.SYSTEM, interviewText(update), now, now.plus(policy.activeRetention()), update, null, null, source, null);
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
        return withPairLock(conversation.companyId(), conversation.candidateId(), () -> {
            Conversation current = requireConversation(command.conversationId());
            authorize(current, command.senderId());
            return appendAndFanoutMessage(current, command.senderId(), clientMsgId, sanitizedContent, null);
        });
    }

    @Override
    public ChatMessage editMessage(EditMessageCommand command) {
        Conversation chat = requireConversation(command.conversationId());
        return withPairLock(chat.companyId(), chat.candidateId(), () -> editCurrentMessage(command));
    }

    private ChatMessage editCurrentMessage(EditMessageCommand command) {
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
        Conversation chat = requireConversation(command.conversationId());
        return withPairLock(chat.companyId(), chat.candidateId(), () -> deleteCurrentMessage(command));
    }

    private ChatMessage deleteCurrentMessage(DeleteMessageCommand command) {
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
        authorize(conversation, query.userId());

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
        return withPairLock(conversation.companyId(), conversation.candidateId(),
                () -> markCurrentRead(command));
    }

    private ConversationView markCurrentRead(MarkReadCommand command) {
        Conversation conversation = requireConversation(command.conversationId());
        authorize(conversation, command.userId());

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
        ports.blocks().block(candidateId, conversation.companyId(), conversation.recruiterId(), clock.instant());
        log.info("event=chat_recruiter_blocked conversationId={} candidateId={} recruiterId={}",
                conversation.id(), candidateId, conversation.recruiterId());
        publishBlockState(conversation, true);
        return toSingleView(conversation, candidateId);
    }

    @Override
    public ConversationView unblockRecruiter(String candidateId, String conversationId) {
        Conversation conversation = requireCandidateParticipant(candidateId, conversationId);
        ports.blocks().unblock(candidateId, conversation.companyId());
        log.info("event=chat_recruiter_unblocked conversationId={} candidateId={} recruiterId={}",
                conversation.id(), candidateId, conversation.recruiterId());
        publishBlockState(conversation, false);
        return toSingleView(conversation, candidateId);
    }

    @Override
    public ReportResult reportRecruiter(ReportRecruiterCommand command) {
        Conversation conversation = requireCandidateParticipant(command.candidateId(), command.conversationId());
        String cleanNote = MessageContentSanitizer.sanitizeReportNote(command.description());

        ports.blocks().block(command.candidateId(), conversation.companyId(), conversation.recruiterId(), clock.instant());
        publishBlockState(conversation, true);

        // Zero-Admin-Access privacy guarantee: only statistical metadata & candidate's own note are forwarded.
        String metadataSummary = String.format(
                "%s [ChatMetadata: conversationId=%s, recruiterMessageCount=%d]",
                cleanNote,
                conversation.id(),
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
    public void linkApplication(String companyId, String candidateId, JobContext context) {
        withPairLock(companyId, candidateId, () -> {
            ports.conversations().findByPair(companyId, candidateId).ifPresent(chat -> {
                if (chat.link(context)) ports.conversations().save(chat);
            });
            return null;
        });
    }

    @Override
    public void withdrawApplication(String applicationId) {
        ports.conversations().findByApplicationId(applicationId).ifPresent(chat ->
                withPairLock(chat.companyId(), chat.candidateId(), () -> {
                    withdrawCurrent(applicationId);
                    return null;
                }));
    }

    private void withdrawCurrent(String applicationId) {
        ports.conversations().findByApplicationId(applicationId).ifPresent(conversation -> {
            Instant now = clock.instant();
            if (!conversation.withdraw(applicationId, now)) return;
            ports.conversations().save(conversation);
            if (conversation.status() != ConversationStatus.CLOSED) return;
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
        if (ports.blocks().isBlocked(conversation.candidateId(), conversation.companyId())) {
            return;
        }
        String partnerId = conversation.partnerOf(command.senderId());
        ports.realtime().publishEventToUser(partnerId, new RealtimeChatEvent(
                "TYPING",
                conversation.id(),
                Map.of("senderId", command.senderId(), "isTyping", command.isTyping()),
                clock.instant()));
    }

    private void authorize(Conversation chat, String userId) {
        if (chat.isCandidate(userId)) return;
        chat.authorizeCompanyViewer(userId, ports.scope().companyFor(userId));
    }

    private static ChatDomainException withdrawn() {
        return new ChatDomainException(ChatErrorCode.APPLICATION_CLOSED, "Ứng viên đã rút đơn");
    }

    private Conversation createVerifiedConversation(StartConversationCommand command, ApplicationContext appContext) {
        Conversation draft = Conversation.initiate(
                appContext, command.recruiterId(), clock.instant(), policy.activeRetention());
        try {
            return ports.conversations().save(draft);
        } catch (DuplicateKeyException race) {
            return ports.conversations().findByPair(appContext.companyId(), appContext.candidateId())
                    .orElseThrow(() -> race);
        }
    }

    private ChatMessage appendAndFanoutMessage(
            Conversation conversation,
            String senderId,
            String clientMsgId,
            String sanitizedContent,
            JobContext source) {
        PersistMessageResult result = persistText(conversation, senderId, clientMsgId, sanitizedContent, source, null);
        if (result.newlyCreated()) fanoutText(conversation, result.message());
        return result.message();
    }

    private PersistMessageResult persistText(Conversation conversation, String senderId, String clientMsgId,
                                             String sanitizedContent, JobContext source, AttachedJob attachment) {
        boolean isBlocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.companyId());
        conversation.validateCanSendMessage(senderId, isBlocked, policy.maxPendingRecruiterMessages());

        // BSON dates have millisecond precision. Send the same timestamp over REST and WebSocket.
        Instant now = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        Instant expireAt = now.plus(policy.activeRetention());
        ChatMessage candidateMsg = ChatMessage.createText(
                conversation.id(), senderId, clientMsgId, sanitizedContent, now, expireAt, source, attachment);

        PersistMessageResult persisted = ports.messages().saveIdempotent(candidateMsg);
        if (persisted.newlyCreated()) {
            conversation.applyNewMessage(persisted.message(), now, policy.activeRetention());
            ports.conversations().save(conversation);
        }
        return persisted;
    }

    private void fanoutText(Conversation conversation, ChatMessage message) {
        String senderId = message.senderId();
        JobContext source = message.context();
        Instant now = message.createdAt();
        String recipientId = conversation.partnerOf(senderId);
        RealtimeChatEvent newMsgEvent = new RealtimeChatEvent(
                "MESSAGE_CREATED",
                conversation.id(),
                Map.of(
                        "message", RealtimeMessagePayload.from(message),
                        "conversationStatus", conversation.status().name()),
                now);
        ports.realtime().publishEventToUser(recipientId, newMsgEvent);

        if (!ports.realtime().isUserOnline(recipientId)) {
            String senderName = conversation.isRecruiter(senderId)
                    ? conversation.snapshot().companyName()
                    : conversation.snapshot().candidateName();
            ports.offlinePush().notifyOfflineRecipientIfAllowed(new OfflinePushRequest(
                    recipientId, conversation.id(), message.id(),
                    senderName, message.attachedJob() != null ? message.attachedJob().title()
                            : source == null ? "" : source.jobTitle()));
        }

        log.info("event=chat_message_sent conversationId={} messageId={} status={}",
                conversation.id(), message.id(), conversation.status());
    }

    // The caller has verified every application and grouped them by company and candidate.
    ChatMessage deliverBulk(String sender, List<ApplicationContext> applications, String clientId,
                            String content, AttachedJob job, BulkRequestPort batches) {
        var first = applications.getFirst();
        return withPairLock(first.companyId(), first.candidateId(), () -> {
            BulkWrite saved = batches.inTransaction(() -> writeBulk(sender, applications, clientId, content, job));
            if (saved.result().newlyCreated()) {
                try {
                    fanoutText(saved.conversation(), saved.result().message());
                } catch (RuntimeException failure) {
                    // The transaction has committed. A transient notification error must not cause a second send.
                    log.warn("event=bulk_chat_fanout_failed messageId={}", saved.result().message().id());
                }
            }
            return saved.result().message();
        });
    }

    private record BulkWrite(Conversation conversation, PersistMessageResult result) {}

    private BulkWrite writeBulk(String sender, List<ApplicationContext> applications, String clientId,
                                String content, AttachedJob job) {
        var first = applications.getFirst();
        Conversation chat = ports.conversations().findByPair(first.companyId(), first.candidateId())
                .orElseGet(() -> Conversation.initiate(first, sender, clock.instant(), policy.activeRetention()));
        chat.authorizeCompanyViewer(sender, first.companyId());
        // Recover after a lost batch acknowledgement, even if this message used the final pending slot.
        var previous = ports.messages().findByClientId(chat.id(), sender, clientId);
        if (previous.isPresent()) return new BulkWrite(chat, new PersistMessageResult(previous.get(), false));

        JobContext source = null;
        for (ApplicationContext app : applications) {
            if (!app.companyId().equals(chat.companyId()) || !app.candidateId().equals(chat.candidateId())) {
                throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Sai người nhận");
            }
            if (app.isClosedForChat() || chat.withdrawn().contains(app.applicationId())) continue;
            var context = new JobContext(app.applicationId(), app.jobId(), app.snapshot().jobTitle());
            chat.link(context);
            if (source == null) source = context;
        }
        if (source == null) throw withdrawn();
        return new BulkWrite(chat, persistText(chat, sender, clientId, content, source, job));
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
        authorize(conversation, actorId);
        boolean isBlocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.companyId());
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
        boolean blocked = ports.blocks().isBlocked(conversation.candidateId(), conversation.companyId());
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
