package com.searchjob.application.interfaceadapter.presenter.rest;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.model.InterviewModels.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.*;

public final class InterviewResponses {
    private InterviewResponses() {}
    @Schema(requiredProperties={"id", "fullName"})
    public record CandidateBrief(UUID id, String fullName) {}
    @Schema(requiredProperties={"id", "name"})
    public record CompanyBrief(UUID id, String name) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name="CandidateInterview", requiredProperties={"id", "applicationId", "startTime", "endTime", "mode", "invitationStatus", "status", "version", "invitationRevision", "timezone"})
    public record CandidateView(UUID id, UUID applicationId, UUID jobId, String jobTitle, CompanyBrief company, CandidateBrief candidate,
            String round, Instant startTime, Instant endTime, String timezone, Interview.Mode mode, String location,
            String meetingUrl, List<String> interviewers, String message, Interview.InvitationStatus invitationStatus,
            long invitationRevision, Interview.Status status, String declineReason, String cancelReason,
            Interview.Result result, Instant createdAt, Instant updatedAt, long version) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Schema(name="RecruiterInterview", requiredProperties={"id", "applicationId", "startTime", "endTime", "mode", "invitationStatus", "status", "version", "invitationRevision", "timezone"})
    public record RecruiterView(@JsonUnwrapped CandidateView interview,
            @Schema(description="Ghi chú đánh giá nội bộ, chỉ trả cho nhà tuyển dụng; không xuất hiện trong phản hồi dành cho ứng viên") String resultNote) {}
    @Schema(name="InterviewPageMeta", requiredProperties={"page", "pageSize", "totalItems", "totalPages"})
    public record Meta(int page, int pageSize, long totalItems, long totalPages) {}
    @Schema(requiredProperties={"items", "meta"})
    public record CandidatePage(List<CandidateView> items, Meta meta) {}
    @Schema(requiredProperties={"items", "meta"})
    public record RecruiterPage(List<RecruiterView> items, Meta meta) {}
    @Schema(requiredProperties={"items"})
    public record InterviewList(List<RecruiterView> items) {}
    public record HistoryView(UUID id, UUID interviewId, UUID actorId, String action, RecruiterView before, RecruiterView after, Instant createdAt) {}
    public record HistoryList(List<HistoryView> items) {}
    public static CandidateView candidate(Interview i) {
        var d = i.details();
        return new CandidateView(i.id(), i.applicationId(), i.jobId(), i.jobTitle(), i.companyName() == null ? null : new CompanyBrief(i.companyId(), i.companyName()), new CandidateBrief(i.applicantId(), i.candidateName() == null ? "" : i.candidateName()),
                d.round(), d.startTime(), d.endTime(), d.timezone(), d.mode(), d.location(), d.meetingUrl(), d.interviewers(), d.message(),
                i.invitationStatus(), i.invitationRevision(), i.status(), i.declineReason(), i.cancelReason(), i.result(), i.createdAt(), i.updatedAt(), i.version());
    }
    public static RecruiterView recruiter(Interview i) { return i == null ? null : new RecruiterView(candidate(i), i.resultNote()); }
    private static Meta meta(Page p) { return new Meta(p.page(), p.pageSize(), p.totalItems(), (p.totalItems() + p.pageSize() - 1) / p.pageSize()); }
    public static CandidatePage candidatePage(Page p) { return new CandidatePage(p.items().stream().map(InterviewResponses::candidate).toList(), meta(p)); }
    public static RecruiterPage recruiterPage(Page p) { return new RecruiterPage(p.items().stream().map(InterviewResponses::recruiter).toList(), meta(p)); }
    public static HistoryList history(List<History> history) {
        return new HistoryList(history.stream().map(h -> new HistoryView(h.id(), h.interviewId(), h.actorId(), h.action(), recruiter(h.before()), recruiter(h.after()), h.createdAt())).toList());
    }
}
