package com.searchjob.chat.domain.model;

/**
 * Lightweight denormalized metadata cached once per conversation so inbox listing requires 0 cross-service RPCs.
 */
public record ConversationSnapshot(
        String jobTitle,
        String companyName,
        String companyLogo,
        String candidateName,
        String candidateAvatar
) {
    public ConversationSnapshot {
        jobTitle = (jobTitle == null || jobTitle.isBlank()) ? "Vị trí tuyển dụng" : jobTitle.trim();
        companyName = (companyName == null || companyName.isBlank()) ? "Doanh nghiệp" : companyName.trim();
        candidateName = (candidateName == null || candidateName.isBlank()) ? "Ứng viên" : candidateName.trim();
    }
}
