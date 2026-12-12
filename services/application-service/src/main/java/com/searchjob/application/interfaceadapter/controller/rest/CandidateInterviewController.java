package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.model.InterviewModels.Caller;
import com.searchjob.application.interfaceadapter.controller.rest.dto.InterviewRequests.RespondRequest;
import com.searchjob.application.interfaceadapter.presenter.rest.InterviewResponses;
import com.searchjob.application.interfaceadapter.presenter.rest.InterviewResponses.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping(value="/api/v1/candidate/interviews", produces="application/json")
@Tag(name="Phỏng vấn - Ứng viên", description="Lời mời đã gửi và lịch sử phỏng vấn của ứng viên đang đăng nhập")
@SecurityRequirement(name="bearerAuth")
@PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:read') or hasAuthority('application:*'))")
@ApiResponses({@ApiResponse(responseCode="401", description="Yêu cầu đăng nhập bằng Bearer token", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))), @ApiResponse(responseCode="403", description="Không có quyền thực hiện thao tác", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
        @ApiResponse(responseCode="404", description="Không tìm thấy lịch; lịch còn là bản nháp hoặc thuộc ứng viên khác", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
        @ApiResponse(responseCode="409", description="Xung đột: phiên bản cũ (STALE_VERSION), lời mời đã thay đổi (STALE_INVITATION), đã phản hồi (INTERVIEW_ALREADY_RESPONDED), đã hết thời gian phản hồi (INTERVIEW_RESPONSE_CLOSED) hoặc lịch đã bị hủy", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
        @ApiResponse(responseCode="422", description="Dữ liệu yêu cầu không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))), @ApiResponse(responseCode="503", description="Dịch vụ phụ thuộc tạm thời không khả dụng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))})
public class CandidateInterviewController {
    private final InterviewCommands commands;
    private final InterviewRead reads;
    public CandidateInterviewController(InterviewCommands commands, InterviewRead reads) { this.commands = commands; this.reads = reads; }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping @Operation(operationId="listCandidateInterviews", summary="Danh sách lời mời phỏng vấn đã gửi cho ứng viên", description="Phân trang bắt đầu từ 1; lọc ngày theo timezone. Không trả bản nháp chưa gửi hoặc ghi chú nội bộ. Dữ liệu có thể cập nhật chậm hơn thao tác ghi trong thời gian ngắn do đồng bộ CDC.")
    public CandidatePage list(@Parameter(hidden=true) @AuthenticationPrincipal UUID user, @RequestParam(required=false) UUID applicationId,
            @RequestParam(required=false) UUID jobId, @RequestParam(required=false) Interview.Status status,
            @RequestParam(required=false) Interview.InvitationStatus invitationStatus, @RequestParam(required=false) LocalDate from,
            @RequestParam(required=false) LocalDate to, @RequestParam(defaultValue="Asia/Ho_Chi_Minh") String timezone,
            @RequestParam(defaultValue="1") @Min(1) @Max(10000) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        return InterviewResponses.candidatePage(reads.list(new Caller(user, null), RecruiterInterviewController.filter(applicationId, jobId, status, invitationStatus, from, to, timezone, page, pageSize)));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/{interviewId}") @Operation(operationId="getCandidateInterview", summary="Xem chi tiết lời mời phỏng vấn, không gồm ghi chú nội bộ")
    public CandidateView detail(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user) { return InterviewResponses.candidate(reads.detail(new Caller(user, null), id)); }
    @ApiResponse(responseCode="200", description="Thành công")
    @PostMapping("/{interviewId}/respond")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:read') or hasAuthority('application:*'))")
    @Operation(operationId="respondInterview", summary="Xác nhận hoặc từ chối lời mời phỏng vấn hiện tại", description="Gửi version và invitationRevision lấy từ dữ liệu mới nhất. Từ chối lời mời không đồng nghĩa rút hoặc từ chối hồ sơ ứng tuyển. Phản hồi cho lịch cũ sẽ bị chặn. Dùng Idempotency-Key để gửi lại yêu cầu an toàn.")
    public CandidateView respond(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Valid @RequestBody RespondRequest request,
            @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        var context = new InterviewCommands.Context(new Caller(user, null), correlation == null ? UUID.randomUUID() : correlation, key);
        return InterviewResponses.candidate(commands.respond(context, id, request.version(), request.invitationRevision(), Interview.InvitationStatus.valueOf(request.response().name()), request.reason()));
    }
}
