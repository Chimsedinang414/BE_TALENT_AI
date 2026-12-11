package com.searchjob.application.usecase.boundary;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.util.UUID;

/** Transport-independent input boundary for appointment commands. */
public interface InterviewCommands {
    record Context(Caller caller, UUID correlationId, String idempotencyKey) {}
    Interview create(Context context, Create request);
    Interview update(Context context, UUID id, long version, Patch patch);
    Interview send(Context context, UUID id, long version);
    Interview cancel(Context context, UUID id, long version, String reason);
    Interview respond(Context context, UUID id, long version, long revision, Interview.InvitationStatus response, String reason);
    Interview result(Context context, UUID id, long version, Interview.Result result, String note);
}
