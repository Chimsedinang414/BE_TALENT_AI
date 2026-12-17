package com.searchjob.chat.adapter.out.persistence;

import com.searchjob.chat.adapter.out.persistence.document.ConversationDocument;
import com.searchjob.chat.adapter.out.persistence.document.ConversationDocument.LastMsgSubDocument;
import com.searchjob.chat.adapter.out.persistence.document.ConversationDocument.SnapshotSubDocument;
import com.searchjob.chat.adapter.out.persistence.document.MessageDocument;
import com.searchjob.chat.domain.model.ChatMessage;
import com.searchjob.chat.domain.model.Conversation;
import com.searchjob.chat.domain.model.ConversationSnapshot;
import com.searchjob.chat.domain.model.ConversationStatus;
import com.searchjob.chat.domain.model.LastMessagePreview;
import com.searchjob.chat.domain.model.MessageType;

/**
 * Stateless mapper between MongoDB BSON documents and pure domain aggregates.
 */
final class ChatPersistenceMapper {

    private ChatPersistenceMapper() {
    }

    static ConversationDocument toDocument(Conversation domain) {
        ConversationDocument doc = new ConversationDocument();
        doc.id = domain.id();
        doc.appId = domain.applicationId();
        doc.contexts = domain.contexts();
        doc.withdrawn = domain.withdrawn();
        doc.jobId = domain.jobId();
        doc.companyId = domain.companyId();
        doc.recruiterId = domain.recruiterId();
        doc.candidateId = domain.candidateId();
        doc.status = domain.status().name();
        doc.pendingMsgCount = domain.pendingMessageCount();
        doc.totalRecruiterMsgs = domain.totalRecruiterMessages();
        doc.recruiterUnread = domain.recruiterUnreadCount();
        doc.candidateUnread = domain.candidateUnreadCount();
        doc.recruiterReadMsgId = domain.recruiterLastReadMessageId();
        doc.candidateReadMsgId = domain.candidateLastReadMessageId();

        SnapshotSubDocument snap = new SnapshotSubDocument();
        snap.jobTitle = domain.snapshot().jobTitle();
        snap.companyName = domain.snapshot().companyName();
        snap.companyLogo = domain.snapshot().companyLogo();
        snap.candidateName = domain.snapshot().candidateName();
        snap.candidateAvatar = domain.snapshot().candidateAvatar();
        doc.snapshot = snap;

        if (domain.lastMessage() != null) {
            LastMsgSubDocument last = new LastMsgSubDocument();
            last.id = domain.lastMessage().id();
            last.senderId = domain.lastMessage().senderId();
            last.preview = domain.lastMessage().preview();
            last.at = domain.lastMessage().createdAt();
            doc.lastMsg = last;
        }
        doc.closedAt = domain.closedAt();
        doc.createdAt = domain.createdAt();
        doc.updatedAt = domain.updatedAt();
        doc.expireAt = domain.expireAt();
        return doc;
    }

    static Conversation toDomain(ConversationDocument doc) {
        ConversationSnapshot snapshot = doc.snapshot == null
                ? new ConversationSnapshot(null, null, null, null, null)
                : new ConversationSnapshot(
                        doc.snapshot.jobTitle,
                        doc.snapshot.companyName,
                        doc.snapshot.companyLogo,
                        doc.snapshot.candidateName,
                        doc.snapshot.candidateAvatar);

        LastMessagePreview lastPreview = doc.lastMsg == null
                ? null
                : new LastMessagePreview(doc.lastMsg.id, doc.lastMsg.senderId, doc.lastMsg.preview, doc.lastMsg.at);

        return new Conversation.Builder()
                .id(doc.id)
                .applicationId(doc.appId)
                .contexts(doc.contexts)
                .withdrawn(doc.withdrawn)
                .jobId(doc.jobId)
                .companyId(doc.companyId)
                .recruiterId(doc.recruiterId)
                .candidateId(doc.candidateId)
                .snapshot(snapshot)
                .status(ConversationStatus.valueOf(doc.status))
                .pendingMessageCount(doc.pendingMsgCount)
                .totalRecruiterMessages(doc.totalRecruiterMsgs)
                .recruiterUnreadCount(doc.recruiterUnread)
                .candidateUnreadCount(doc.candidateUnread)
                .recruiterLastReadMessageId(doc.recruiterReadMsgId)
                .candidateLastReadMessageId(doc.candidateReadMsgId)
                .lastMessage(lastPreview)
                .closedAt(doc.closedAt)
                .createdAt(doc.createdAt)
                .updatedAt(doc.updatedAt)
                .expireAt(doc.expireAt)
                .build();
    }

    static MessageDocument toDocument(ChatMessage domain) {
        MessageDocument doc = new MessageDocument();
        doc.id = domain.id();
        doc.convId = domain.conversationId();
        doc.senderId = domain.senderId();
        doc.clientMsgId = domain.clientMessageId();
        doc.type = domain.type().wireValue();
        doc.content = domain.content();
        doc.interview = domain.interview();
        doc.context = domain.context();
        doc.attachedJob = domain.attachedJob();
        doc.createdAt = domain.createdAt();
        doc.editedAt = domain.editedAt();
        doc.deletedAt = domain.deletedAt();
        doc.expireAt = domain.expireAt();
        return doc;
    }

    static ChatMessage toDomain(MessageDocument doc) {
        return new ChatMessage(
                doc.id,
                doc.convId,
                doc.senderId,
                doc.clientMsgId,
                MessageType.fromWireValue(doc.type),
                doc.content,
                doc.createdAt,
                doc.expireAt,
                doc.interview,
                doc.editedAt,
                doc.deletedAt, doc.context, doc.attachedJob);
    }
}
