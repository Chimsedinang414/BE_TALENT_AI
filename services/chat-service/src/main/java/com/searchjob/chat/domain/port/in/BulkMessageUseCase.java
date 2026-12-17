package com.searchjob.chat.domain.port.in;

import java.util.List;

public interface BulkMessageUseCase {
    Result send(Command command);

    record Command(String recruiterId, boolean recruiter, String bearerToken, String correlationId,
                   String clientRequestId, List<String> applicationIds, String content, String attachedJobId) {}

    enum Status { SENT, FAILED }

    record Delivery(String applicationId, String candidateId, String conversationId,
                    String messageId, Status status, String reason) {
        public static Delivery failed(String applicationId, String candidateId, String reason) {
            return new Delivery(applicationId, candidateId, null, null, Status.FAILED, reason);
        }
    }

    record Result(String clientRequestId, int totalApplications, int totalCandidates, int duplicatesRemoved,
                  int successCount, int failedCount, List<Delivery> results) {}
}
