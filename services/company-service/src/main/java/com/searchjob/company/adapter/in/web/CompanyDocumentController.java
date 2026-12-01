package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.request.DocumentDecisionRequest;
import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.company.application.dto.response.CompanyDocumentResponse;
import com.searchjob.company.application.port.in.CompanyDocumentUseCase;
import com.searchjob.company.domain.model.CompanyDocumentType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Company Verification Documents", description = "Endpoints quản lý hồ sơ, tài liệu pháp lý phục vụ xác thực doanh nghiệp")
@SecurityRequirement(name = "Bearer Authentication")
public class CompanyDocumentController {

    private final CompanyDocumentUseCase documentService;

    public CompanyDocumentController(CompanyDocumentUseCase documentService) {
        this.documentService = documentService;
    }

    @PostMapping(value = "/recruiter/company/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            summary = "Nhà tuyển dụng tải lên hồ sơ/giấy phép xác thực doanh nghiệp",
            description = "Tải lên tệp tài liệu pháp lý (ĐKKD, giấy phép hoạt động, căn cước ĐDPL) dạng PDF, JPG, PNG (tối đa 10MB)"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "Tải tài liệu thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Tệp không hợp lệ hoặc quá kích thước",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "413", description = "Tệp vượt giới hạn 10 MB",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "Không thể lưu tài liệu trên dịch vụ lưu trữ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyDocumentResponse> uploadDocument(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "Loại tài liệu: BUSINESS_REGISTRATION, TAX_REGISTRATION, OPERATION_LICENSE, REPRESENTATIVE_ID, OTHER")
            @RequestParam(value = "documentType", defaultValue = "BUSINESS_REGISTRATION") CompanyDocumentType documentType,
            @Parameter(description = "File tài liệu pháp lý (PDF, PNG, JPG)")
            @RequestParam("file") MultipartFile file,
            HttpServletRequest servletRequest
    ) {
        return ApiResponse.success(documentService.uploadDocument(userId, documentType, MultipartUpload.from(file), WebMapping.context(servletRequest)));
    }

    @GetMapping("/recruiter/company/documents")
    @Operation(summary = "Nhà tuyển dụng xem danh sách hồ sơ xác thực đã tải lên")
    public ApiResponse<List<CompanyDocumentResponse>> getMyDocuments(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.success(documentService.getMyDocuments(userId));
    }

    @DeleteMapping("/recruiter/company/documents/{id}")
    @Operation(summary = "Nhà tuyển dụng xóa tài liệu xác thực chưa duyệt")
    public ApiResponse<Void> deleteDocument(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID id,
            HttpServletRequest servletRequest
    ) {
        documentService.deleteDocument(userId, id, WebMapping.context(servletRequest));
        return ApiResponse.success(null);
    }

    @GetMapping("/admin/companies/{companyId}/documents")
    @Operation(summary = "Admin xem danh sách tài liệu thẩm định của một doanh nghiệp")
    public ApiResponse<List<CompanyDocumentResponse>> getCompanyDocumentsForAdmin(
            @PathVariable UUID companyId
    ) {
        return ApiResponse.success(documentService.getCompanyDocumentsForAdmin(companyId));
    }

    @PatchMapping("/admin/documents/{id}/verification")
    @Operation(summary = "Admin phê duyệt hoặc từ chối từng tài liệu xác thực")
    public ApiResponse<CompanyDocumentResponse> decideDocument(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody DocumentDecisionRequest request,
            HttpServletRequest servletRequest
    ) {
        return ApiResponse.success(documentService.decideDocument(id, adminId, RequestMapper.command(request), WebMapping.context(servletRequest)));
    }
}
