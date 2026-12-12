package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.model.InterviewModels.*;
import com.searchjob.application.interfaceadapter.controller.rest.dto.InterviewRequests.*;
import com.searchjob.application.interfaceadapter.presenter.rest.InterviewResponses;
import com.searchjob.application.interfaceadapter.presenter.rest.InterviewResponses.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping(value="/api/v1/recruiter", produces="application/json")
@Tag(name="Phỏng vấn - Nhà tuyển dụng", description="Quản lý lịch, lời mời, nhiều vòng phỏng vấn và đánh giá nội bộ")
@SecurityRequirement(name="bearerAuth")
@PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:read') or hasAuthority('application:*'))")
@ApiResponses({@ApiResponse(responseCode="401", description="Yêu cầu đăng nhập bằng Bearer token", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))), @ApiResponse(responseCode="403", description="Không có quyền thực hiện thao tác", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
        @ApiResponse(responseCode="404", description="Không tìm thấy lịch phỏng vấn thuộc công ty của nhà tuyển dụng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))), @ApiResponse(responseCode="409", description="Xung đột: phiên bản cũ (STALE_VERSION), trùng lịch (INTERVIEW_TIME_CONFLICT), trạng thái lịch không hợp lệ (INVALID_INTERVIEW_STATE), dùng lại khóa cho yêu cầu khác (IDEMPOTENCY_KEY_REUSED) hoặc hồ sơ chưa ở bước phù hợp", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
        @ApiResponse(responseCode="422", description="Dữ liệu yêu cầu không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))), @ApiResponse(responseCode="503", description="Dịch vụ phụ thuộc tạm thời không khả dụng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))})
public class RecruiterInterviewController {
    private static final String WRITE = "hasRole('RECRUITER') and (hasAuthority('application:update') or hasAuthority('application:*'))";
    private final InterviewCommands commands;
    private final InterviewRead reads;
    private final ProfileGateway profiles;
    public RecruiterInterviewController(InterviewCommands commands, InterviewRead reads, ProfileGateway profiles) { this.commands = commands; this.reads = reads; this.profiles = profiles; }
    private Caller caller(UUID user, String bearer) { return new Caller(user, profiles.ownCompany(bearer)); }
    private InterviewCommands.Context context(UUID user, String bearer, String key, UUID correlation) { return new InterviewCommands.Context(caller(user, bearer), correlation == null ? UUID.randomUUID() : correlation, key); }

    @PostMapping("/interviews") @PreAuthorize(WRITE)
    @Operation(operationId="createInterview", summary="Tạo lịch nháp hoặc gửi lời mời phỏng vấn ngay", description="Hồ sơ phải ở trạng thái shortlisted hoặc interview_scheduled. sendInvitation mặc định là true; truyền false để lưu nháp và chưa thông báo cho ứng viên. Gửi lời mời sẽ kiểm tra trùng lịch và chuyển hồ sơ shortlisted sang interview_scheduled trong cùng giao dịch. Dùng Idempotency-Key để gửi lại yêu cầu an toàn và nhận kết quả ban đầu.")
    @ApiResponse(responseCode="201", description="Tạo lịch phỏng vấn thành công")
    public ResponseEntity<RecruiterView> create(@Parameter(hidden=true) @AuthenticationPrincipal UUID user,
            @Parameter(hidden=true) @RequestHeader("Authorization") String bearer, @Valid @RequestBody CreateRequest request,
            @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        var result = commands.create(context(user, bearer, key, correlation), request.command());
        return ResponseEntity.created(URI.create("/api/v1/recruiter/interviews/" + result.id())).body(InterviewResponses.recruiter(result));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/interviews") @Operation(operationId="listInterviews", summary="Danh sách lịch phỏng vấn của công ty", description="Phân trang bắt đầu từ 1. Bộ lọc from/to bao gồm các buổi giao với khoảng ngày theo timezone, kể cả buổi qua nửa đêm. Dữ liệu đọc qua CDC nên có thể cập nhật chậm hơn thao tác ghi trong thời gian ngắn.")
    public RecruiterPage list(@Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @RequestParam(required=false) UUID applicationId, @RequestParam(required=false) UUID jobId,
            @RequestParam(required=false) Interview.Status status, @RequestParam(required=false) Interview.InvitationStatus invitationStatus,
            @RequestParam(required=false) LocalDate from, @RequestParam(required=false) LocalDate to,
            @RequestParam(defaultValue="Asia/Ho_Chi_Minh") String timezone,
            @RequestParam(defaultValue="1") @Min(1) @Max(10000) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int pageSize) {
        return InterviewResponses.recruiterPage(reads.list(caller(user, bearer), filter(applicationId, jobId, status, invitationStatus, from, to, timezone, page, pageSize)));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/interviews/{interviewId}") @Operation(operationId="getInterview", summary="Xem chi tiết lịch phỏng vấn và ghi chú đánh giá nội bộ")
    public RecruiterView detail(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) { return InterviewResponses.recruiter(reads.detail(caller(user, bearer), id)); }

    @ApiResponse(responseCode="200", description="Thành công")
    @PatchMapping("/interviews/{interviewId}") @PreAuthorize(WRITE)
    @Operation(operationId="updateInterview", summary="Cập nhật hoặc đổi lịch phỏng vấn", description="Bắt buộc gửi version hiện tại. Thay đổi thời gian, múi giờ, vòng, hình thức, địa chỉ hoặc link họp sẽ đặt lời mời đã gửi về pending và tăng invitationRevision để ứng viên xác nhận lại. Lịch nháp vẫn được giữ riêng tư. Thay đổi thông tin khác giữ phản hồi hiện có và thông báo cho ứng viên.")
    public RecruiterView update(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Valid @RequestBody UpdateRequest request, @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return InterviewResponses.recruiter(commands.update(context(user, bearer, key, correlation), id, request.version(), request.command()));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @PostMapping("/interviews/{interviewId}/send-invitation") @PreAuthorize(WRITE)
    @Operation(operationId="sendInterviewInvitation", summary="Gửi lịch nháp hoặc gửi lại lời mời đang chờ phản hồi", description="Bắt buộc gửi version. Lời mời accepted/declined cần được đổi lịch để yêu cầu phản hồi mới. Hệ thống tạo thông báo trong ứng dụng và đưa email vào hàng đợi; việc gửi SMTP được xử lý bất đồng bộ.")
    public RecruiterView send(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Valid @RequestBody VersionRequest request, @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return InterviewResponses.recruiter(commands.send(context(user, bearer, key, correlation), id, request.version()));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @PostMapping("/interviews/{interviewId}/cancel") @PreAuthorize(WRITE)
    @Operation(operationId="cancelInterview", summary="Hủy lịch phỏng vấn kèm lý do", description="Giữ lại lịch sử và không tự từ chối hồ sơ ứng tuyển. Hủy bản nháp chưa gửi sẽ không thông báo cho ứng viên.")
    public RecruiterView cancel(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Valid @RequestBody CancelRequest request, @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return InterviewResponses.recruiter(commands.cancel(context(user, bearer, key, correlation), id, request.version(), request.reason()));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @PutMapping("/interviews/{interviewId}/result") @PreAuthorize(WRITE)
    @Operation(operationId="saveInterviewResult", summary="Ghi hoặc chỉnh sửa kết quả phỏng vấn nội bộ", description="Chỉ ghi kết quả cho buổi đã được ứng viên xác nhận và đã qua endTime; bắt buộc gửi version. Thao tác chuyển buổi sang completed, không tự thay đổi trạng thái hồ sơ và không gửi đánh giá nội bộ cho ứng viên.")
    public RecruiterView result(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Valid @RequestBody ResultRequest request, @RequestHeader(value="Idempotency-Key", required=false) String key, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return InterviewResponses.recruiter(commands.result(context(user, bearer, key, correlation), id, request.version(), request.result(), request.note()));
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/applications/{applicationId}/interviews") @Operation(operationId="listApplicationInterviews", summary="Xem tất cả vòng phỏng vấn của một hồ sơ ứng tuyển")
    public InterviewList applicationInterviews(@PathVariable UUID applicationId, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) {
        return new InterviewList(reads.applicationInterviews(caller(user, bearer), applicationId).stream().map(InterviewResponses::recruiter).toList());
    }
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/interviews/{interviewId}/history") @Operation(operationId="getInterviewHistory", summary="Xem lịch sử thay đổi lịch và phản hồi trước đây, chỉ dành cho nhà tuyển dụng")
    public HistoryList history(@PathVariable("interviewId") UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) { return InterviewResponses.history(reads.history(caller(user, bearer), id)); }

    static Filter filter(UUID application, UUID job, Interview.Status status, Interview.InvitationStatus invitation,
            LocalDate from, LocalDate to, String timezone, int page, int size) {
        try {
            var zone = ZoneId.of(timezone);
            return new Filter(application, job, status, invitation, from == null ? null : from.atStartOfDay(zone).toInstant(),
                    to == null ? null : to.plusDays(1).atStartOfDay(zone).toInstant(), page, size);
        } catch (DateTimeException e) { throw Interview.invalid("Invalid timezone or date range"); }
    }
}
