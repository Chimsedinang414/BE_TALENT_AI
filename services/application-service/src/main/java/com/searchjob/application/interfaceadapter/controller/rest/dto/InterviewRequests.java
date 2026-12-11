package com.searchjob.application.interfaceadapter.controller.rest.dto;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;

public final class InterviewRequests {
    private InterviewRequests() {}
    @Schema(name="InterviewCreateRequest")
    public record CreateRequest(@NotNull UUID applicationId, @Size(max=200) String round,
            @NotNull @Schema(example="2027-01-15T02:00:00Z") Instant startTime,
            @NotNull @Schema(example="2027-01-15T03:00:00Z") Instant endTime,
            @Schema(defaultValue="Asia/Ho_Chi_Minh") String timezone, @NotNull Interview.Mode mode,
            @Size(max=1000) String location, @Size(max=2000) String meetingUrl,
            @Size(max=30) List<@NotBlank @Size(max=200) String> interviewers, @Size(max=3000) String message,
            @Schema(defaultValue="true") Boolean sendInvitation) {
        public Create command() { return new Create(applicationId, new Interview.Details(round, startTime, endTime, timezone, mode, location, meetingUrl, interviewers, message), !Boolean.FALSE.equals(sendInvitation)); }
    }
    @Schema(name="InterviewUpdateRequest")
    public record UpdateRequest(@NotNull @PositiveOrZero Long version, @Size(max=200) String round, Instant startTime, Instant endTime,
            String timezone, Interview.Mode mode, @Size(max=1000) String location, @Size(max=2000) String meetingUrl,
            @Size(max=30) List<@NotBlank @Size(max=200) String> interviewers, @Size(max=3000) String message) {
        public Patch command() { return new Patch(round, startTime, endTime, timezone, mode, location, meetingUrl, interviewers, message); }
    }
    @Schema(name="InterviewVersionRequest")
    public record VersionRequest(@NotNull @PositiveOrZero Long version) {}
    @Schema(name="InterviewCancelRequest")
    public record CancelRequest(@NotNull @PositiveOrZero Long version, @NotBlank @Size(max=500) String reason) {}
    @Schema(name="InterviewResultRequest")
    public record ResultRequest(@NotNull @PositiveOrZero Long version, @NotNull Interview.Result result, @Size(max=2000) String note) {}
    public enum Response { accepted, declined }
    @Schema(name="InterviewRespondRequest")
    public record RespondRequest(@NotNull @PositiveOrZero Long version, @NotNull @Positive Long invitationRevision,
            @NotNull Response response, @Size(max=500) String reason) {}
}
