package com.searchjob.chat.application.service;

import com.searchjob.chat.application.config.ChatPolicySettings;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.ConversationSnapshot;
import com.searchjob.chat.domain.model.ConversationStatus;
import com.searchjob.chat.domain.model.LastMessagePreview;
import com.searchjob.chat.domain.model.MessageType;
import com.searchjob.chat.domain.model.ReportReason;
import com.searchjob.chat.domain.port.in.ConversationUseCase.DeleteMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.EditMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.MarkReadCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.ReportRecruiterCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.SendMessageCommand;
import com.searchjob.chat.domain.port.in.ConversationUseCase.StartConversationCommand;
import com.searchjob.chat.domain.port.out.ApplicationVerificationPort;
import com.searchjob.chat.domain.port.out.ChatBlockRepositoryPort;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import com.searchjob.chat.domain.port.out.CompanyReportPort;
import com.searchjob.chat.domain.port.out.CompanyReportPort.CompanyReportSubmission;
import com.searchjob.chat.domain.port.out.CompanyReportPort.SubmissionResult;
import com.searchjob.chat.domain.port.out.ConversationRepositoryPort;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort;
import com.searchjob.chat.domain.port.out.MessageRepositoryPort.PersistMessageResult;
import com.searchjob.chat.domain.port.out.OfflinePushNotificationPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeChatEvent;
import com.searchjob.chat.domain.port.out.RealtimeChatPort.RealtimeMessagePayload;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatApplicationServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T03:00:00Z");
    private static final String APP_ID = "11111111-1111-1111-1111-111111111111";
    private static final String JOB_ID = "22222222-2222-2222-2222-222222222222";
    private static final String COMPANY_ID = "33333333-3333-3333-3333-333333333333";
    private static final String RECRUITER_ID = "44444444-4444-4444-4444-444444444444";
    private static final String CANDIDATE_ID = "55555555-5555-5555-5555-555555555555";

    @Mock private ConversationRepositoryPort conversationRepo;
    @Mock private MessageRepositoryPort messageRepo;
    @Mock private ChatBlockRepositoryPort blockRepo;
    @Mock private ApplicationVerificationPort appVerifier;
    @Mock private CompanyReportPort companyReporter;
    @Mock private RealtimeChatPort realtime;
    @Mock private OfflinePushNotificationPort offlinePush;
    @Mock private ChatRateLimitPort rateLimiter;

    private final Map<String, Conversation> inMemoryConversations = new ConcurrentHashMap<>();
    private final Map<String, ChatMessage> inMemoryMessages = new ConcurrentHashMap<>();
    private Instant currentTime;
    private ChatApplicationService service;

    @BeforeEach
    void setUp() {
        inMemoryConversations.clear();
        inMemoryMessages.clear();
        currentTime = FIXED_NOW;
        ChatDependencies deps = new ChatDependencies(
                conversationRepo, messageRepo, blockRepo, appVerifier,
                companyReporter, realtime, offlinePush, rateLimiter);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentTime;
            }
        };
        service = new ChatApplicationService(
                deps,
                new ChatPolicySettings(Duration.ofDays(90), Duration.ofDays(7), 3, Duration.ofMinutes(15)),
                mutableClock);

        lenient().when(conversationRepo.save(any())).thenAnswer(inv -> {
            Conversation conv = inv.getArgument(0);
            inMemoryConversations.put(conv.id(), conv);
            return conv;
        });
        lenient().when(conversationRepo.findById(any()))
                .thenAnswer(inv -> Optional.ofNullable(inMemoryConversations.get(inv.getArgument(0))));
        lenient().when(conversationRepo.findByApplicationId(any()))
                .thenAnswer(inv -> inMemoryConversations.values().stream()
                        .filter(c -> c.applicationId().equals(inv.getArgument(0)))
                        .findFirst());
        lenient().when(conversationRepo.updateLastMessagePreviewIfMatch(any(), any(), any())).thenReturn(true);
        lenient().when(messageRepo.saveIdempotent(any())).thenAnswer(inv -> {
            ChatMessage msg = inv.getArgument(0);
            if (msg != null) {
                inMemoryMessages.put(msg.id(), msg);
            }
            return new PersistMessageResult(msg, true);
        });
        lenient().when(messageRepo.findByIdAndConversationId(any(), any())).thenAnswer(inv -> {
            ChatMessage msg = inMemoryMessages.get(inv.getArgument(0));
            String convId = inv.getArgument(1);
            return msg != null && msg.conversationId().equals(convId) ? Optional.of(msg) : Optional.empty();
        });
        lenient().when(messageRepo.updateContent(any(), any(), any(), any(), any())).thenAnswer(inv -> {
            String convId = inv.getArgument(0);
            String msgId = inv.getArgument(1);
            String senderId = inv.getArgument(2);
            String newContent = inv.getArgument(3);
            Instant editedAt = inv.getArgument(4);
            ChatMessage existing = inMemoryMessages.get(msgId);
            if (existing == null || !existing.conversationId().equals(convId)
                    || !existing.senderId().equals(senderId) || existing.isDeleted()) {
                return Optional.empty();
            }
            ChatMessage updated = existing.withEditedContent(newContent, editedAt);
            inMemoryMessages.put(msgId, updated);
            return Optional.of(updated);
        });
        lenient().when(messageRepo.markDeleted(any(), any(), any(), any())).thenAnswer(inv -> {
            String convId = inv.getArgument(0);
            String msgId = inv.getArgument(1);
            String senderId = inv.getArgument(2);
            Instant deletedAt = inv.getArgument(3);
            ChatMessage existing = inMemoryMessages.get(msgId);
            if (existing == null || !existing.conversationId().equals(convId)
                    || !existing.senderId().equals(senderId) || existing.isDeleted()) {
                return Optional.empty();
            }
            ChatMessage deleted = existing.withDeleted(deletedAt);
            inMemoryMessages.put(msgId, deleted);
            return Optional.of(deleted);
        });
    }

    @Test
    void should_createPendingReplyConversationAndTriggerOfflinePush_when_recruiterStartsConversationAndCandidateOffline() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        when(realtime.isUserOnline(CANDIDATE_ID)).thenReturn(false);

        // Act
        var result = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "cmsg-1", "Chào bạn, mời bạn trao đổi thêm!", "corr-1"));

        // Assert
        assertThat(result.conversation().conversation().status()).isEqualTo(ConversationStatus.PENDING_REPLY);
        assertThat(result.conversation().conversation().candidateUnreadCount()).isEqualTo(1);
        assertThat(result.conversation().conversation().expireAt()).isEqualTo(FIXED_NOW.plus(Duration.ofDays(90)));
        verify(offlinePush).notifyOfflineRecipientIfAllowed(any());

        ArgumentCaptor<RealtimeChatEvent> eventCaptor = ArgumentCaptor.forClass(RealtimeChatEvent.class);
        verify(realtime).publishEventToUser(eq(CANDIDATE_ID), eventCaptor.capture());
        assertThat(eventCaptor.getValue().eventType()).isEqualTo("MESSAGE_CREATED");
        assertThat(eventCaptor.getValue().payload()).isInstanceOf(Map.class);
        Map<?, ?> eventPayload = (Map<?, ?>) eventCaptor.getValue().payload();
        assertThat(eventPayload.get("message")).isInstanceOf(RealtimeMessagePayload.class);
        assertThat(eventPayload.get("conversationStatus")).isEqualTo("PENDING_REPLY");
    }

    @Test
    void should_rejectStartConversation_when_callerIsCandidate() {
        // Arrange
        StartConversationCommand candidateAttempt = new StartConversationCommand(
                CANDIDATE_ID, false, "Bearer jwt", APP_ID, "cmsg-1", "Em chào anh/chị", "corr-1");

        // Act & Assert
        assertThatThrownBy(() -> service.startConversation(candidateAttempt))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CHAT_FORBIDDEN);
    }

    @Test
    void should_rejectStartConversation_when_applicationIsRejected_butAllow_when_applicationIsHired() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("rejected"));

        // Act & Assert (rejected is locked)
        assertThatThrownBy(() -> service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "cmsg-1", "Chào bạn", "corr-1")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.APPLICATION_CLOSED);

        // Arrange & Act (hired remains open per business decision)
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("hired"));
        var hiredConv = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "cmsg-2", "Chào mừng bạn gia nhập công ty!", "corr-2"));
        assertThat(hiredConv.conversation().conversation().status()).isEqualTo(ConversationStatus.PENDING_REPLY);
    }

    @Test
    void should_capRecruiterAtThreePendingMessages_andActivateConversation_when_candidateReplies() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("reviewing"));
        when(realtime.isUserOnline(any())).thenReturn(true);

        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Tin 1", "corr"));
        String convId = started.conversation().conversation().id();
        service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "m2", "Tin 2"));
        service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "m3", "Tin 3"));

        // Act & Assert: 4th recruiter message before reply is blocked
        assertThatThrownBy(() -> service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "m4", "Tin 4")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CHAT_AWAITING_CANDIDATE_REPLY);

        // Candidate replies -> unlocks ACTIVE two-way chat
        service.sendMessage(new SendMessageCommand(CANDIDATE_ID, convId, "c1", "Dạ em sẵn sàng phỏng vấn ạ!"));
        Conversation afterReply = inMemoryConversations.get(convId);
        assertThat(afterReply.status()).isEqualTo(ConversationStatus.ACTIVE);

        // Recruiter can now send freely
        ChatMessage m4 = service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "m4", "Tuyệt vời, hẹn bạn 10h sáng mai"));
        assertThat(m4.content()).contains("10h sáng mai");
        verify(offlinePush, never()).notifyOfflineRecipientIfAllowed(any());
    }

    @Test
    void should_notIncrementUnreadTwice_when_duplicateClientMessageIdIsRetried() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "dup-1", "Xin chào", "corr"));
        String convId = started.conversation().conversation().id();

        when(messageRepo.saveIdempotent(any()))
                .thenReturn(new PersistMessageResult(started.message(), false));

        // Act
        ChatMessage retried = service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "dup-1", "Xin chào"));

        // Assert
        assertThat(retried.id()).isEqualTo(started.message().id());
        assertThat(inMemoryConversations.get(convId).candidateUnreadCount()).isEqualTo(1);
    }

    @Test
    void should_advanceReadWatermarkAndClearUnread_when_markReadCalled() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Xin chào", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();
        when(messageRepo.findByIdAndConversationId(msgId, convId)).thenReturn(Optional.of(started.message()));

        // Act
        var view = service.markRead(new MarkReadCommand(CANDIDATE_ID, convId, msgId));

        // Assert
        assertThat(view.conversation().candidateUnreadCount()).isZero();
        assertThat(view.conversation().candidateLastReadMessageId()).isEqualTo(msgId);
    }

    @Test
    void should_autoBlockAndForwardZeroMessageContent_when_candidateReportsRecruiter() {
        // Arrange
        String secretChatContent = "NỘI_DUNG_TIN_NHẮN_RIÊNG_TƯ_TUYỆT_MẬT_KHÔNG_ĐƯỢC_LỘ_CHO_ADMIN";
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer rec-jwt", APP_ID, "m1", secretChatContent, "corr"));
        String convId = started.conversation().conversation().id();

        when(companyReporter.submitCompanyReport(any())).thenReturn(new SubmissionResult(true, "rep-123"));

        // Act
        var reportResult = service.reportRecruiter(new ReportRecruiterCommand(
                CANDIDATE_ID,
                "Bearer cand-jwt",
                convId,
                ReportReason.SALARY_SCAM,
                "Nhà tuyển dụng yêu cầu đóng phí giữ chỗ phỏng vấn",
                "corr-rep"));

        // Assert
        assertThat(reportResult.blocked()).isTrue();
        assertThat(reportResult.forwardedToModeration()).isTrue();
        verify(blockRepo).block(eq(CANDIDATE_ID), eq(RECRUITER_ID), eq(FIXED_NOW));

        ArgumentCaptor<CompanyReportSubmission> captor = ArgumentCaptor.forClass(CompanyReportSubmission.class);
        verify(companyReporter).submitCompanyReport(captor.capture());
        assertThat(captor.getValue().sanitizedMetadataDescription())
                .contains("Nhà tuyển dụng yêu cầu đóng phí")
                .contains("recruiterMessageCount=1")
                .doesNotContain(secretChatContent);
    }

    @Test
    void should_lockConversationReadOnlyAndShortenTtlToSevenDays_when_applicationCloses() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Xin chào", "corr"));
        String convId = started.conversation().conversation().id();

        // Act
        service.closeConversationByApplicationId(APP_ID);

        // Assert
        Conversation closed = inMemoryConversations.get(convId);
        assertThat(closed.status()).isEqualTo(ConversationStatus.CLOSED);
        assertThat(closed.expireAt()).isEqualTo(FIXED_NOW.plus(Duration.ofDays(7)));
        verify(messageRepo).shortenExpirationByConversationId(convId, FIXED_NOW.plus(Duration.ofDays(7)));

        assertThatThrownBy(() -> service.sendMessage(new SendMessageCommand(CANDIDATE_ID, convId, "c1", "Trả lời muộn")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CONVERSATION_CLOSED);
    }

    @Test
    void should_editOwnMessageSetEditedTagUpdatePreviewAndFanoutToBothParticipants_when_withinEditWindow() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Hẹn bạn 9h sáng mai", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();
        clearInvocations(realtime, conversationRepo);
        currentTime = FIXED_NOW.plus(Duration.ofMinutes(10));

        // Act
        ChatMessage edited = service.editMessage(new EditMessageCommand(
                RECRUITER_ID, convId, msgId, "Hẹn bạn 10h sáng mai nhé"));

        // Assert
        assertThat(edited.content()).isEqualTo("Hẹn bạn 10h sáng mai nhé");
        assertThat(edited.isEdited()).isTrue();
        assertThat(edited.editedAt()).isEqualTo(currentTime);
        assertThat(edited.isDeleted()).isFalse();
        verify(conversationRepo).updateLastMessagePreviewIfMatch(convId, msgId, "Hẹn bạn 10h sáng mai nhé");

        ArgumentCaptor<RealtimeChatEvent> recruiterEvent = ArgumentCaptor.forClass(RealtimeChatEvent.class);
        ArgumentCaptor<RealtimeChatEvent> candidateEvent = ArgumentCaptor.forClass(RealtimeChatEvent.class);
        verify(realtime).publishEventToUser(eq(RECRUITER_ID), recruiterEvent.capture());
        verify(realtime).publishEventToUser(eq(CANDIDATE_ID), candidateEvent.capture());
        assertThat(recruiterEvent.getValue().eventType()).isEqualTo("MESSAGE_UPDATED");
        assertThat(candidateEvent.getValue().eventType()).isEqualTo("MESSAGE_UPDATED");
        RealtimeMessagePayload payload = (RealtimeMessagePayload) ((Map<?, ?>) candidateEvent.getValue().payload()).get("message");
        assertThat(payload.edited()).isTrue();
        assertThat(payload.editedAt()).isEqualTo(currentTime);
        assertThat(payload.content()).isEqualTo("Hẹn bạn 10h sáng mai nhé");
    }

    @Test
    void should_keepMessageUnedited_when_editedContentIsUnchanged() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Xin chào bạn", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();
        clearInvocations(realtime, messageRepo);

        // Act
        ChatMessage unchanged = service.editMessage(new EditMessageCommand(
                RECRUITER_ID, convId, msgId, "  Xin chào bạn  "));

        // Assert
        assertThat(unchanged.isEdited()).isFalse();
        assertThat(unchanged.editedAt()).isNull();
        verify(messageRepo, never()).updateContent(any(), any(), any(), any(), any());
        verify(realtime, never()).publishEventToUser(any(), any());
    }

    @Test
    void should_rejectEditMessage_when_editWindowExpired() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Tin gốc", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();
        currentTime = FIXED_NOW.plus(Duration.ofMinutes(15)).plusSeconds(1);

        // Act & Assert
        assertThatThrownBy(() -> service.editMessage(new EditMessageCommand(
                RECRUITER_ID, convId, msgId, "Tin đã sửa quá hạn")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.MESSAGE_EDIT_WINDOW_EXPIRED);
    }

    @Test
    void should_rejectEditOrDelete_when_callerIsNotSender() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Tin của NTD", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();

        // Act & Assert
        assertThatThrownBy(() -> service.editMessage(new EditMessageCommand(
                CANDIDATE_ID, convId, msgId, "Ứng viên sửa trộm")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CHAT_FORBIDDEN);

        assertThatThrownBy(() -> service.deleteMessage(new DeleteMessageCommand(
                CANDIDATE_ID, convId, msgId)))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CHAT_FORBIDDEN);
    }

    @Test
    void should_rejectEditAndDelete_when_messageIsSystemType() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Chào bạn", "corr"));
        String convId = started.conversation().conversation().id();
        ChatMessage systemMsg = new ChatMessage(
                "sys-msg-1", convId, RECRUITER_ID, "sys-1", MessageType.SYSTEM,
                "Lời mời phỏng vấn", FIXED_NOW, FIXED_NOW.plus(Duration.ofDays(90)), null);
        inMemoryMessages.put(systemMsg.id(), systemMsg);

        // Act & Assert
        assertThatThrownBy(() -> service.editMessage(new EditMessageCommand(
                RECRUITER_ID, convId, systemMsg.id(), "Sửa tin hệ thống")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.MESSAGE_NOT_MODIFIABLE);

        assertThatThrownBy(() -> service.deleteMessage(new DeleteMessageCommand(
                RECRUITER_ID, convId, systemMsg.id())))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.MESSAGE_NOT_MODIFIABLE);
    }

    @Test
    void should_recallMessageWipeContentUpdatePreviewAndFanout_when_senderDeletesEvenAfterEditWindow() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Tin gửi nhầm", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();
        clearInvocations(realtime, conversationRepo);
        // Delete after 3 hours -> still allowed (no time window on recall)
        currentTime = FIXED_NOW.plus(Duration.ofHours(3));

        // Act
        ChatMessage deleted = service.deleteMessage(new DeleteMessageCommand(RECRUITER_ID, convId, msgId));

        // Assert
        assertThat(deleted.isDeleted()).isTrue();
        assertThat(deleted.deletedAt()).isEqualTo(currentTime);
        assertThat(deleted.content()).isEmpty();
        assertThat(deleted.isEdited()).isFalse();
        verify(conversationRepo).updateLastMessagePreviewIfMatch(
                convId, msgId, LastMessagePreview.RECALLED_PREVIEW_TEXT);

        ArgumentCaptor<RealtimeChatEvent> eventCaptor = ArgumentCaptor.forClass(RealtimeChatEvent.class);
        verify(realtime).publishEventToUser(eq(CANDIDATE_ID), eventCaptor.capture());
        verify(realtime).publishEventToUser(eq(RECRUITER_ID), any());
        assertThat(eventCaptor.getValue().eventType()).isEqualTo("MESSAGE_DELETED");
        RealtimeMessagePayload payload = (RealtimeMessagePayload) ((Map<?, ?>) eventCaptor.getValue().payload()).get("message");
        assertThat(payload.deleted()).isTrue();
        assertThat(payload.content()).isEmpty();

        // Deleting again is idempotent (no duplicate DB update or realtime fan-out)
        clearInvocations(realtime, messageRepo);
        ChatMessage secondDelete = service.deleteMessage(new DeleteMessageCommand(RECRUITER_ID, convId, msgId));
        assertThat(secondDelete.isDeleted()).isTrue();
        verify(messageRepo, never()).markDeleted(any(), any(), any(), any());
        verify(realtime, never()).publishEventToUser(any(), any());

        // Editing a recalled message is rejected
        assertThatThrownBy(() -> service.editMessage(new EditMessageCommand(
                RECRUITER_ID, convId, msgId, "Cố sửa tin đã thu hồi")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.MESSAGE_NOT_MODIFIABLE);
    }

    @Test
    void should_notUpdateLastMessagePreview_when_olderMessageIsEditedOrDeleted() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Tin cũ", "corr"));
        String convId = started.conversation().conversation().id();
        String olderMsgId = started.message().id();
        service.sendMessage(new SendMessageCommand(RECRUITER_ID, convId, "m2", "Tin mới nhất"));
        clearInvocations(conversationRepo);

        // Act
        service.editMessage(new EditMessageCommand(RECRUITER_ID, convId, olderMsgId, "Tin cũ đã sửa"));
        service.deleteMessage(new DeleteMessageCommand(RECRUITER_ID, convId, olderMsgId));

        // Assert
        verify(conversationRepo, never()).updateLastMessagePreviewIfMatch(any(), any(), any());
        assertThat(inMemoryConversations.get(convId).lastMessage().preview()).isEqualTo("Tin mới nhất");
    }

    @Test
    void should_rejectEditAndDelete_when_conversationIsClosedOrBlocked() {
        // Arrange
        when(appVerifier.verifyForRecruiter(eq(APP_ID), any(), any())).thenReturn(sampleContext("submitted"));
        var started = service.startConversation(new StartConversationCommand(
                RECRUITER_ID, true, "Bearer jwt", APP_ID, "m1", "Xin chào", "corr"));
        String convId = started.conversation().conversation().id();
        String msgId = started.message().id();

        when(blockRepo.isBlocked(CANDIDATE_ID, RECRUITER_ID)).thenReturn(true);
        assertThatThrownBy(() -> service.deleteMessage(new DeleteMessageCommand(RECRUITER_ID, convId, msgId)))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CHAT_BLOCKED);

        when(blockRepo.isBlocked(CANDIDATE_ID, RECRUITER_ID)).thenReturn(false);
        service.closeConversationByApplicationId(APP_ID);
        assertThatThrownBy(() -> service.editMessage(new EditMessageCommand(RECRUITER_ID, convId, msgId, "Sửa lúc đóng")))
                .isInstanceOf(ChatDomainException.class)
                .extracting(ex -> ((ChatDomainException) ex).errorCode())
                .isEqualTo(ChatErrorCode.CONVERSATION_CLOSED);
    }

    private static ApplicationContext sampleContext(String status) {
        return new ApplicationContext(
                APP_ID,
                JOB_ID,
                COMPANY_ID,
                CANDIDATE_ID,
                status,
                new ConversationSnapshot("Backend Java Engineer", "TalentAI Corp", null, "Anh Quân", null));
    }
}
