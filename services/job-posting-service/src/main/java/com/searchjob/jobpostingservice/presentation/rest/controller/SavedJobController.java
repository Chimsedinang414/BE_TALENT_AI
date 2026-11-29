package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.usecase.SavedJobUseCase;
import com.searchjob.jobpostingservice.presentation.rest.dto.request.SavedJobRequest;
import com.searchjob.jobpostingservice.presentation.rest.dto.response.ApiResponse;
import com.searchjob.jobpostingservice.application.result.PageResponse;
import com.searchjob.jobpostingservice.application.service.SavedJobService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/saved-jobs")
@Tag(name = "Candidate Saved Jobs", description = "Endpoints quản lý danh sách việc làm đã lưu của ứng viên")
public class SavedJobController {
    private final SavedJobUseCase service;

    @GetMapping
    @Operation(
            summary = "Xem danh sách việc làm đã lưu",
            description = "Lấy danh sách các tin tuyển dụng mà ứng viên đã đánh dấu lưu để xem lại hoặc ứng tuyển sau",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách việc làm đã lưu phân trang"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_CANDIDATE")
    })
    public ApiResponse<PageResponse<SavedJobService.SavedItem>> list(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "Số trang (bắt đầu từ 0)")
            @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int page,
            @Parameter(description = "Số lượng phần tử mỗi trang")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return ApiResponse.success(service.list(userId, page, size));
    }

    @PostMapping
    @Operation(
            summary = "Lưu tin tuyển dụng",
            description = "Ứng viên đánh dấu lưu một tin tuyển dụng vào danh sách yêu thích",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lưu việc làm thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu không hợp lệ"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_CANDIDATE"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy tin tuyển dụng")
    })
    public ApiResponse<SavedJobService.SavedResult> save(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody SavedJobRequest request) {
        return ApiResponse.success(service.save(userId, request.jobPostId()));
    }

    @DeleteMapping
    @Operation(
            summary = "Xóa việc làm khỏi danh sách đã lưu",
            description = "Bỏ lưu một tin tuyển dụng khỏi danh sách yêu thích của ứng viên",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "Xóa thành công, không có nội dung trả về"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_CANDIDATE")
    })
    public ResponseEntity<Void> remove(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "ID của tin tuyển dụng cần bỏ lưu", required = true)
            @RequestParam UUID jobPostId) {
        service.remove(userId, jobPostId);
        return ResponseEntity.noContent().build();
    }
}
