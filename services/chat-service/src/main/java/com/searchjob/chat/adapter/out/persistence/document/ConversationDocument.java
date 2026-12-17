package com.searchjob.chat.adapter.out.persistence.document;

import com.searchjob.chat.domain.model.JobContext;
import java.util.List;
import java.util.Set;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * Compact flat MongoDB document for the {@code conversations} collection (matches V007 validator).
 */
@Document(collection = "conversations")
public class ConversationDocument {

    @Id
    public String id;

    @Field("appId")
    public String appId;
    public List<JobContext> contexts;
    public Set<String> withdrawn;

    @Field("jobId")
    public String jobId;

    @Field("companyId")
    public String companyId;

    @Field("recruiterId")
    public String recruiterId;

    @Field("candidateId")
    public String candidateId;

    @Field("status")
    public String status;

    @Field("pendingMsgCount")
    public int pendingMsgCount;

    @Field("totalRecruiterMsgs")
    public int totalRecruiterMsgs;

    @Field("recruiterUnread")
    public int recruiterUnread;

    @Field("candidateUnread")
    public int candidateUnread;

    @Field("recruiterReadMsgId")
    public String recruiterReadMsgId;

    @Field("candidateReadMsgId")
    public String candidateReadMsgId;

    @Field("snapshot")
    public SnapshotSubDocument snapshot;

    @Field("lastMsg")
    public LastMsgSubDocument lastMsg;

    @Field("closedAt")
    public Instant closedAt;

    @Field("createdAt")
    public Instant createdAt;

    @Field("updatedAt")
    public Instant updatedAt;

    @Field("expireAt")
    public Instant expireAt;

    public static class SnapshotSubDocument {
        public String jobTitle;
        public String companyName;
        public String companyLogo;
        public String candidateName;
        public String candidateAvatar;
    }

    public static class LastMsgSubDocument {
        public String id;
        public String senderId;
        public String preview;
        public Instant at;
    }
}
