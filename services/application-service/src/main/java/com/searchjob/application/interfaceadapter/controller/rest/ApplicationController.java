package com.searchjob.application.interfaceadapter.controller.rest;

import com.searchjob.application.interfaceadapter.controller.rest.dto.Requests.*;
import com.searchjob.application.interfaceadapter.presenter.rest.Responses.*;
import com.searchjob.application.interfaceadapter.presenter.rest.*;
import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.model.Actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@ApiResponses({
    @ApiResponse(responseCode="400", description="Dữ liệu hoặc tham số không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="401", description="Thiếu access token hoặc token không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="403", description="Không đủ vai trò hoặc quyền application tương ứng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class))),
    @ApiResponse(responseCode="503", description="Dịch vụ phụ thuộc hoặc database không sẵn sàng", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
})
public class ApplicationController {
    private final SubmitApplication submitUseCase;
    private final ListCandidateApplications candidateListUseCase;
    private final ListRecruiterApplications recruiterListUseCase;
    private final GetApplicationDetail detailUseCase;
    private final GetApplicationHistory historyUseCase;
    private final DownloadApplicationResume downloadUseCase;
    private final WithdrawApplication withdrawUseCase;
    private final UpdateApplicationStatus updateUseCase;
    private final ApplicationPresenter applicationPresenter;
    private final ApplicationPagePresenter applicationPagePresenter;
    private final HistoryPresenter historyPresenter;
    private final DownloadPresenter downloadPresenter;
    public ApplicationController(SubmitApplication submitUseCase, ListCandidateApplications candidateListUseCase, ListRecruiterApplications recruiterListUseCase, GetApplicationDetail detailUseCase, GetApplicationHistory historyUseCase, DownloadApplicationResume downloadUseCase, WithdrawApplication withdrawUseCase, UpdateApplicationStatus updateUseCase, ApplicationPresenter applicationPresenter, ApplicationPagePresenter applicationPagePresenter, HistoryPresenter historyPresenter, DownloadPresenter downloadPresenter) {
        this.submitUseCase = submitUseCase;
        this.candidateListUseCase = candidateListUseCase;
        this.recruiterListUseCase = recruiterListUseCase;
        this.detailUseCase = detailUseCase;
        this.historyUseCase = historyUseCase;
        this.downloadUseCase = downloadUseCase;
        this.withdrawUseCase = withdrawUseCase;
        this.updateUseCase = updateUseCase;
        this.applicationPresenter = applicationPresenter;
        this.applicationPagePresenter = applicationPagePresenter;
        this.historyPresenter = historyPresenter;
        this.downloadPresenter = downloadPresenter;
    }
    private static final String READ = "(hasRole('CANDIDATE') or hasRole('RECRUITER')) and (hasAuthority('application:read') or hasAuthority('application:*'))";
    @Tag(name="Ứng viên")
    @Operation(summary="Nộp hồ sơ ứng tuyển", description="Cần CANDIDATE và application:create hoặc application:*. Gửi jobId của tin đang nhận hồ sơ, resumeId của CV thuộc ứng viên. Lưu bản chụp tin, hồ sơ và bản sao CV khi nộp.")
    @ApiResponse(responseCode="201", description="Thành công")
    @ApiResponse(responseCode="409", description="Hồ sơ trùng, version cũ hoặc chuyển trạng thái không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @PostMapping("/applications")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:create') or hasAuthority('application:*'))")
    public ResponseEntity<Envelope<ApplicationView>> submit(@Parameter(hidden=true) @AuthenticationPrincipal UUID user,
            @Parameter(hidden=true) @RequestHeader("Authorization") String bearer, @Valid @RequestBody Submit request,
            @Parameter(description="UUID theo dõi yêu cầu; bỏ trống để server tự sinh") @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        var result = submitUseCase.execute(new SubmitApplication.Input(user, bearer, request.toCommand(), correlation(correlation)), applicationPresenter);
        return ResponseEntity.created(URI.create("/api/v1/applications/" + result.data().id())).body(result);
    }
    @Tag(name="Ứng viên")
    @Operation(summary="Xem hồ sơ đã ứng tuyển", description="Cần CANDIDATE và application:read hoặc application:*. Chỉ trả hồ sơ của tài khoản hiện tại, mới nhất trước; hỗ trợ lọc trạng thái và phân trang.")
    @ApiResponse(responseCode="200", description="Thành công")
    @GetMapping("/applications")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:read') or hasAuthority('application:*'))")
    public Envelope<PageData<ApplicationView>> list(@Parameter(hidden=true) @AuthenticationPrincipal UUID user,
            @Parameter(description="Lọc trạng thái; bỏ trống để lấy tất cả") @RequestParam(required=false) ApplicationStatus status,
            @Parameter(description="Trang bắt đầu từ 0", example="0") @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @Parameter(description="Số bản ghi mỗi trang, từ 1 đến 100", example="20") @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return candidateListUseCase.execute(new ListCandidateApplications.Input(user, status, page, size), applicationPagePresenter);
    }
    @Tag(name="Hồ sơ ứng tuyển")
    @Operation(summary="Xem chi tiết hồ sơ ứng tuyển", description="Cần CANDIDATE hoặc RECRUITER và application:read hoặc application:*. Chỉ ứng viên sở hữu hồ sơ hoặc nhà tuyển dụng của công ty nhận hồ sơ được xem. id là ID hồ sơ, không phải ID tin.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @GetMapping("/applications/{id}") @PreAuthorize(READ)
    public Envelope<ApplicationView> detail(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) Authentication auth, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) {
        return detailUseCase.execute(new GetApplicationDetail.Input(id, actor(auth), bearer), applicationPresenter);
    }
    @Tag(name="Hồ sơ ứng tuyển")
    @Operation(summary="Xem lịch sử trạng thái", description="Quyền truy cập giống API chi tiết. Trả trạng thái trước và sau, người thay đổi, ghi chú và thời gian theo phiên bản tăng dần.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @GetMapping("/applications/{id}/history") @PreAuthorize(READ)
    public Envelope<List<History>> history(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) Authentication auth, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) {
        return historyUseCase.execute(new GetApplicationHistory.Input(id, actor(auth), bearer), historyPresenter);
    }
    @Tag(name="Hồ sơ ứng tuyển")
    @Operation(summary="Lấy bản sao CV đã nộp", description="Nhà tuyển dụng của đúng công ty và ứng viên sở hữu đơn gọi endpoint này. Trả thông tin tải bản sao CV lưu lúc nộp, không đọc GET /api/v1/cvs/{id}. Không thuộc phạm vi đơn trả 404.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @GetMapping("/applications/{id}/resume") @PreAuthorize(READ)
    public Envelope<Download> download(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) Authentication auth, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer) {
        return downloadUseCase.execute(new DownloadApplicationResume.Input(id, actor(auth), bearer), downloadPresenter);
    }
    @Tag(name="Ứng viên")
    @Operation(summary="Rút hồ sơ ứng tuyển", description="Cần CANDIDATE và application:delete hoặc application:*. Chỉ rút hồ sơ của mình. Không rút được khi rejected hoặc hired; hồ sơ đã withdrawn được trả lại. Gửi version mới nhất từ API chi tiết.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @ApiResponse(responseCode="409", description="Hồ sơ trùng, version cũ hoặc chuyển trạng thái không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @PostMapping("/applications/{id}/withdraw")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:delete') or hasAuthority('application:*'))")
    public Envelope<ApplicationView> withdraw(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user,
            @Valid @RequestBody Withdraw request, @Parameter(description="UUID theo dõi yêu cầu; bỏ trống để server tự sinh") @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return withdrawUseCase.execute(new WithdrawApplication.Input(id, user, request.toCommand(), correlation(correlation)), applicationPresenter);
    }
    @Tag(name="Nhà tuyển dụng")
    @Operation(summary="Xem ứng viên của tin tuyển dụng", description="Cần RECRUITER và application:read hoặc application:*. id là ID tin thuộc công ty của nhà tuyển dụng. Hỗ trợ lọc trạng thái và phân trang.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @GetMapping("/recruiter/jobs/{id}/applications")
    @PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:read') or hasAuthority('application:*'))")
    public Envelope<PageData<ApplicationView>> recruiterList(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) @RequestHeader("Authorization") String bearer,
            @Parameter(description="Lọc trạng thái; bỏ trống để lấy tất cả") @RequestParam(required=false) ApplicationStatus status,
            @Parameter(description="Trang bắt đầu từ 0", example="0") @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @Parameter(description="Số bản ghi mỗi trang, từ 1 đến 100", example="20") @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return recruiterListUseCase.execute(new ListRecruiterApplications.Input(id, bearer, status, page, size), applicationPagePresenter);
    }
    @Tag(name="Nhà tuyển dụng")
    @Operation(summary="Cập nhật trạng thái hồ sơ", description="Cần RECRUITER và application:update hoặc application:*, hồ sơ phải thuộc công ty của mình. Luồng: submitted → reviewing → shortlisted → interview_scheduled → offered → hired. Có thể chuyển sang rejected từ các bước trước hired. Gửi version mới nhất. Offer thông thường cần phỏng vấn completed/passed. Ngoại lệ từ hồ sơ đang xử lý sang offered cần directHireConfirmed=true và directHireReason.")
    @ApiResponse(responseCode="200", description="Thành công")
    @ApiResponse(responseCode="404", description="Tài nguyên không tồn tại hoặc không thuộc phạm vi truy cập", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @ApiResponse(responseCode="409", description="Hồ sơ trùng, version cũ hoặc chuyển trạng thái không hợp lệ", content=@Content(schema=@Schema(implementation=ApiErrors.ErrorBody.class)))
    @PatchMapping("/applications/{id}/status")
    @PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:update') or hasAuthority('application:*'))")
    public Envelope<ApplicationView> update(@Parameter(description="ID hồ sơ ứng tuyển; riêng API recruiter/jobs dùng ID tin tuyển dụng") @PathVariable UUID id, @Parameter(hidden=true) @AuthenticationPrincipal UUID user,
            @Parameter(hidden=true) @RequestHeader("Authorization") String bearer, @Valid @RequestBody UpdateStatus request,
            @Parameter(description="UUID theo dõi yêu cầu; bỏ trống để server tự sinh") @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return updateUseCase.execute(new UpdateApplicationStatus.Input(id, user, bearer, request.toCommand(), correlation(correlation)), applicationPresenter);
    }
    private static Actor actor(Authentication auth) {
        return new Actor((UUID) auth.getPrincipal(),
                auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CANDIDATE")),
                auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER")));
    }
    private static UUID correlation(UUID value) { return value == null ? UUID.randomUUID() : value; }
}
