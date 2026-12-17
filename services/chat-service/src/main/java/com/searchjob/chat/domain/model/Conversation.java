package com.searchjob.chat.domain.model;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Aggregate root representing a company-candidate thread with one or more application contexts.
 * Encapsulates recruiter-first initiation, pending-reply cap, read watermarks, and lifecycle closure.
 */
public class Conversation {

    public static final int DEFAULT_MAX_PENDING_MESSAGES = 3;

    private final String id;
    // The original referral remains available to legacy clients.
    private final String applicationId;
    private final LinkedHashMap<String, JobContext> jobs = new LinkedHashMap<>();
    private final Set<String> withdrawn = new LinkedHashSet<>();
    private String authorizedViewer;
    private final String jobId;
    private final String companyId;
    private final String recruiterId;
    private final String candidateId;
    private final ConversationSnapshot snapshot;
    private ConversationStatus status;
    private int pendingMessageCount;
    private int totalRecruiterMessages;
    private int recruiterUnreadCount;
    private int candidateUnreadCount;
    private String recruiterLastReadMessageId;
    private String candidateLastReadMessageId;
    private LastMessagePreview lastMessage;
    private Instant closedAt;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant expireAt;

    public Conversation(Builder builder) {
        this.id = Objects.requireNonNull(builder.id, "id is required");
        this.applicationId = Objects.requireNonNull(builder.applicationId, "applicationId is required");
        this.jobId = Objects.requireNonNull(builder.jobId, "jobId is required");
        this.companyId = Objects.requireNonNull(builder.companyId, "companyId is required");
        this.recruiterId = Objects.requireNonNull(builder.recruiterId, "recruiterId is required");
        this.candidateId = Objects.requireNonNull(builder.candidateId, "candidateId is required");
        this.snapshot = Objects.requireNonNull(builder.snapshot, "snapshot is required");
        jobs.put(applicationId, new JobContext(applicationId, jobId, snapshot.jobTitle()));
        if (builder.contexts != null) builder.contexts.forEach(ctx -> jobs.put(ctx.applicationId(), ctx));
        if (builder.withdrawn != null) withdrawn.addAll(builder.withdrawn);
        this.status = Objects.requireNonNull(builder.status, "status is required");
        this.pendingMessageCount = builder.pendingMessageCount;
        this.totalRecruiterMessages = builder.totalRecruiterMessages;
        this.recruiterUnreadCount = builder.recruiterUnreadCount;
        this.candidateUnreadCount = builder.candidateUnreadCount;
        this.recruiterLastReadMessageId = builder.recruiterLastReadMessageId;
        this.candidateLastReadMessageId = builder.candidateLastReadMessageId;
        this.lastMessage = builder.lastMessage;
        this.closedAt = builder.closedAt;
        this.createdAt = Objects.requireNonNull(builder.createdAt, "createdAt is required");
        this.updatedAt = Objects.requireNonNull(builder.updatedAt, "updatedAt is required");
        this.expireAt = Objects.requireNonNull(builder.expireAt, "expireAt is required");
    }

    /**
     * Creates a new conversation initiated by the owning recruiter in PENDING_REPLY state.
     */
    public static Conversation initiate(
            ApplicationContext context,
            String recruiterId,
            Instant now,
            Duration activeRetention) {
        if (recruiterId.equals(context.candidateId())) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Nhà tuyển dụng không thể tự mở hội thoại với chính mình");
        }
        return new Builder()
                .id(TimeOrderedIdGenerator.nextId())
                .applicationId(context.applicationId())
                .jobId(context.jobId())
                .companyId(context.companyId())
                .recruiterId(recruiterId)
                .candidateId(context.candidateId())
                .snapshot(context.snapshot())
                .status(ConversationStatus.PENDING_REPLY)
                .createdAt(now)
                .updatedAt(now)
                .expireAt(now.plus(activeRetention))
                .build();
    }

    public List<JobContext> contexts() { return List.copyOf(jobs.values()); }
    public Set<String> withdrawn() { return Set.copyOf(withdrawn); }
    public JobContext context(String appId) { return jobs.get(appId); }

    // Only the authenticated company boundary may grant this request-local permission.
    public void authorizeCompanyViewer(String userId, String verifiedCompanyId) {
        if (!companyId.equals(verifiedCompanyId) || candidateId.equals(userId)) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Không có quyền truy cập hội thoại");
        }
        authorizedViewer = userId;
    }

    public boolean link(JobContext context) {
        String key = context.applicationId();
        if (withdrawn.contains(key)) return false;
        var previous = jobs.get(key);
        if (previous != null && !previous.jobId().equals(context.jobId())) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Đơn ứng tuyển không khớp");
        }
        jobs.put(key, context);
        if (status == ConversationStatus.CLOSED && previous == null && !withdrawn.isEmpty()) {
            status = pendingMessageCount > 0 || totalRecruiterMessages == 0
                    ? ConversationStatus.PENDING_REPLY : ConversationStatus.ACTIVE;
            closedAt = null;
        }
        return !context.equals(previous);
    }

    public boolean withdraw(String appId, Instant now) {
        if (!jobs.containsKey(appId) || !withdrawn.add(appId)) return false;
        if (withdrawn.containsAll(jobs.keySet())) {
            status = ConversationStatus.CLOSED;
            closedAt = now;
        }
        return true;
    }

    public boolean isParticipant(String userId) {
        return isRecruiter(userId) || candidateId.equals(userId);
    }

    public boolean isRecruiter(String userId) {
        return recruiterId.equals(userId) || (userId != null && userId.equals(authorizedViewer));
    }

    public boolean isCandidate(String userId) {
        return candidateId.equals(userId);
    }

    public void requireParticipant(String userId) {
        if (userId == null || !isParticipant(userId)) {
            throw new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN,
                    "Bạn không có quyền truy cập hội thoại này");
        }
    }

    public String partnerOf(String userId) {
        requireParticipant(userId);
        return isRecruiter(userId) ? candidateId : recruiterId;
    }

    public int unreadCountFor(String userId) {
        requireParticipant(userId);
        return isRecruiter(userId) ? recruiterUnreadCount : candidateUnreadCount;
    }

    public String lastReadMessageIdFor(String userId) {
        requireParticipant(userId);
        return isRecruiter(userId) ? recruiterLastReadMessageId : candidateLastReadMessageId;
    }

    public String partnerLastReadMessageIdFor(String userId) {
        requireParticipant(userId);
        return isRecruiter(userId) ? candidateLastReadMessageId : recruiterLastReadMessageId;
    }

    public int pendingReplyRemaining(int maxPendingMessages) {
        if (status != ConversationStatus.PENDING_REPLY) {
            return maxPendingMessages;
        }
        return Math.max(0, maxPendingMessages - pendingMessageCount);
    }

    /**
     * Validates whether {@code senderId} is permitted to post a new message right now.
     */
    public void validateCanSendMessage(String senderId, boolean isBlockedByCandidate, int maxPendingMessages) {
        requireParticipant(senderId);
        if (status == ConversationStatus.CLOSED) {
            throw new ChatDomainException(ChatErrorCode.CONVERSATION_CLOSED,
                    "Đơn ứng tuyển đã đóng, hội thoại hiện ở chế độ chỉ đọc");
        }
        if (isBlockedByCandidate) {
            throw new ChatDomainException(ChatErrorCode.CHAT_BLOCKED,
                    "Hội thoại đang bị chặn, không thể gửi tin nhắn");
        }
        if (status == ConversationStatus.PENDING_REPLY
                && isRecruiter(senderId)
                && pendingMessageCount >= maxPendingMessages) {
            throw new ChatDomainException(ChatErrorCode.CHAT_AWAITING_CANDIDATE_REPLY,
                    "Vui lòng chờ ứng viên phản hồi trước khi gửi thêm tin nhắn");
        }
    }

    /**
     * Validates whether {@code actorId} is permitted to edit or recall an existing message right now.
     */
    public void validateCanModifyMessage(String actorId, boolean isBlockedByCandidate) {
        requireParticipant(actorId);
        if (status == ConversationStatus.CLOSED) {
            throw new ChatDomainException(ChatErrorCode.CONVERSATION_CLOSED,
                    "Đơn ứng tuyển đã đóng, hội thoại hiện ở chế độ chỉ đọc");
        }
        if (isBlockedByCandidate) {
            throw new ChatDomainException(ChatErrorCode.CHAT_BLOCKED,
                    "Hội thoại đang bị chặn, không thể thao tác trên tin nhắn");
        }
    }

    /**
     * Updates the embedded inbox preview in-memory when the latest message is edited or recalled.
     */
    public boolean syncLastMessagePreview(ChatMessage updatedMessage) {
        if (this.lastMessage == null || !this.lastMessage.id().equals(updatedMessage.id())) {
            return false;
        }
        this.lastMessage = LastMessagePreview.fromMessage(updatedMessage);
        return true;
    }

    /**
     * Applies a newly persisted message to conversation state, unread counters, and sliding TTL.
     */
    public void applyNewMessage(ChatMessage message, Instant now, Duration activeRetention) {
        this.lastMessage = LastMessagePreview.fromMessage(message);
        this.updatedAt = now;
        this.expireAt = now.plus(activeRetention);

        if (isRecruiter(message.senderId())) {
            this.candidateUnreadCount += 1;
            this.totalRecruiterMessages += 1;
            this.recruiterLastReadMessageId = message.id();
            if (this.status == ConversationStatus.PENDING_REPLY) {
                this.pendingMessageCount += 1;
            }
            return;
        }

        this.recruiterUnreadCount += 1;
        this.candidateLastReadMessageId = message.id();
        if (this.status == ConversationStatus.PENDING_REPLY) {
            this.status = ConversationStatus.ACTIVE;
            this.pendingMessageCount = 0;
        }
    }

    /**
     * Advances the participant's read watermark monotonically and clears their unread counter.
     *
     * @return true if either the watermark or unread count changed
     */
    public boolean markRead(String userId, String messageId) {
        requireParticipant(userId);
        if (isRecruiter(userId)) {
            boolean advanced = isNewerWatermark(recruiterLastReadMessageId, messageId);
            boolean hadUnread = recruiterUnreadCount > 0;
            if (advanced) {
                recruiterLastReadMessageId = messageId;
            }
            recruiterUnreadCount = 0;
            return advanced || hadUnread;
        }
        boolean advanced = isNewerWatermark(candidateLastReadMessageId, messageId);
        boolean hadUnread = candidateUnreadCount > 0;
        if (advanced) {
            candidateLastReadMessageId = messageId;
        }
        candidateUnreadCount = 0;
        return advanced || hadUnread;
    }

    private static boolean isNewerWatermark(String currentWatermark, String candidateWatermark) {
        if (candidateWatermark == null || candidateWatermark.isBlank()) {
            return false;
        }
        return currentWatermark == null || candidateWatermark.compareTo(currentWatermark) > 0;
    }

    public String id() { return id; }
    public String applicationId() { return applicationId; }
    public String jobId() { return jobId; }
    public String companyId() { return companyId; }
    public String recruiterId() { return recruiterId; }
    public String candidateId() { return candidateId; }
    public ConversationSnapshot snapshot() { return snapshot; }
    public ConversationStatus status() { return status; }
    public int pendingMessageCount() { return pendingMessageCount; }
    public int totalRecruiterMessages() { return totalRecruiterMessages; }
    public int recruiterUnreadCount() { return recruiterUnreadCount; }
    public int candidateUnreadCount() { return candidateUnreadCount; }
    public String recruiterLastReadMessageId() { return recruiterLastReadMessageId; }
    public String candidateLastReadMessageId() { return candidateLastReadMessageId; }
    public LastMessagePreview lastMessage() { return lastMessage; }
    public Instant closedAt() { return closedAt; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public Instant expireAt() { return expireAt; }

    public static final class Builder {
        private String id;
        private String applicationId;
        private List<JobContext> contexts;
        private Set<String> withdrawn;
        public Builder contexts(List<JobContext> value) { contexts = value; return this; }
        public Builder withdrawn(Set<String> value) { withdrawn = value; return this; }
        private String jobId;
        private String companyId;
        private String recruiterId;
        private String candidateId;
        private ConversationSnapshot snapshot;
        private ConversationStatus status = ConversationStatus.PENDING_REPLY;
        private int pendingMessageCount;
        private int totalRecruiterMessages;
        private int recruiterUnreadCount;
        private int candidateUnreadCount;
        private String recruiterLastReadMessageId;
        private String candidateLastReadMessageId;
        private LastMessagePreview lastMessage;
        private Instant closedAt;
        private Instant createdAt;
        private Instant updatedAt;
        private Instant expireAt;

        public Builder id(String id) { this.id = id; return this; }
        public Builder applicationId(String applicationId) { this.applicationId = applicationId; return this; }
        public Builder jobId(String jobId) { this.jobId = jobId; return this; }
        public Builder companyId(String companyId) { this.companyId = companyId; return this; }
        public Builder recruiterId(String recruiterId) { this.recruiterId = recruiterId; return this; }
        public Builder candidateId(String candidateId) { this.candidateId = candidateId; return this; }
        public Builder snapshot(ConversationSnapshot snapshot) { this.snapshot = snapshot; return this; }
        public Builder status(ConversationStatus status) { this.status = status; return this; }
        public Builder pendingMessageCount(int count) { this.pendingMessageCount = count; return this; }
        public Builder totalRecruiterMessages(int count) { this.totalRecruiterMessages = count; return this; }
        public Builder recruiterUnreadCount(int count) { this.recruiterUnreadCount = count; return this; }
        public Builder candidateUnreadCount(int count) { this.candidateUnreadCount = count; return this; }
        public Builder recruiterLastReadMessageId(String id) { this.recruiterLastReadMessageId = id; return this; }
        public Builder candidateLastReadMessageId(String id) { this.candidateLastReadMessageId = id; return this; }
        public Builder lastMessage(LastMessagePreview lastMessage) { this.lastMessage = lastMessage; return this; }
        public Builder closedAt(Instant closedAt) { this.closedAt = closedAt; return this; }
        public Builder createdAt(Instant createdAt) { this.createdAt = createdAt; return this; }
        public Builder updatedAt(Instant updatedAt) { this.updatedAt = updatedAt; return this; }
        public Builder expireAt(Instant expireAt) { this.expireAt = expireAt; return this; }

        public Conversation build() {
            return new Conversation(this);
        }
    }
}
