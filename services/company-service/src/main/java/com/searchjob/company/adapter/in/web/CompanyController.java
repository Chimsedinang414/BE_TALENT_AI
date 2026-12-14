package com.searchjob.company.adapter.in.web;

import com.searchjob.company.adapter.in.web.dto.request.CompanyReasonRequest;
import com.searchjob.company.adapter.in.web.dto.request.CompanySearchRequest;
import com.searchjob.company.adapter.in.web.dto.request.CompanyUpsertRequest;
import com.searchjob.company.adapter.in.web.dto.request.VerificationDecisionRequest;
import com.searchjob.company.adapter.in.web.dto.response.ApiResponse;
import com.searchjob.company.adapter.in.web.dto.response.ErrorResponse;
import com.searchjob.company.application.dto.response.AdminCompanyPageResponse;
import com.searchjob.company.application.dto.response.AdminCompanyResponse;
import com.searchjob.company.application.dto.response.CompanyPageResponse;
import com.searchjob.company.application.dto.response.CompanyResponse;
import com.searchjob.company.application.dto.response.CompanySearchResponse;
import com.searchjob.company.application.dto.response.IndustryResponse;
import com.searchjob.company.application.dto.response.LocationResponse;
import com.searchjob.company.application.port.in.CompanyImageUseCase;
import com.searchjob.company.application.port.in.CompanyCommandUseCase;
import com.searchjob.company.application.port.in.CompanyQueryUseCase;
import com.searchjob.company.application.port.in.CompanyCatalogQueryUseCase;
import com.searchjob.company.domain.model.CompanyStatus;
import com.searchjob.company.domain.model.VerificationStatus;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Company Management", description = "Endpoints quản lý hồ sơ doanh nghiệp, xác thực và danh mục")
public class CompanyController {
    private final CompanyCommandUseCase commands;
    private final CompanyQueryUseCase queries;
    private final CompanyCatalogQueryUseCase catalogs;
    private final CompanyImageUseCase imageService;

    public CompanyController(CompanyCommandUseCase commands, CompanyQueryUseCase queries,
                             CompanyCatalogQueryUseCase catalogs, CompanyImageUseCase imageService) {
        this.commands = commands;
        this.queries = queries;
        this.catalogs = catalogs;
        this.imageService = imageService;
    }

    @PostMapping(value = "/recruiter/company/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Tải lên logo công ty",
            description = "Nhà tuyển dụng tải ảnh logo cho hồ sơ công ty hiện tại (multipart/form-data)",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật logo thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "File ảnh không hợp lệ hoặc vượt quá kích thước",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> uploadLogo(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "File ảnh logo công ty", required = true) @RequestParam("file") MultipartFile file) {
        return ApiResponse.success(imageService.uploadLogo(userId, MultipartUpload.from(file)));
    }

    @PostMapping(value = "/recruiter/company/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Tải lên ảnh bìa (cover) công ty",
            description = "Nhà tuyển dụng tải ảnh bìa cho hồ sơ công ty hiện tại (multipart/form-data)",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật ảnh bìa thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "File ảnh không hợp lệ hoặc vượt quá kích thước",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> uploadCover(
            @AuthenticationPrincipal UUID userId,
            @Parameter(description = "File ảnh bìa công ty", required = true) @RequestParam("file") MultipartFile file) {
        return ApiResponse.success(imageService.uploadCover(userId, MultipartUpload.from(file)));
    }

    @GetMapping("/recruiter/company")
    @Operation(
            summary = "Lấy thông tin hồ sơ doanh nghiệp của Recruiter hiện tại",
            description = "Trả về chi tiết công ty gắn liền với tài khoản Recruiter đang đăng nhập",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Lấy hồ sơ doanh nghiệp thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa xác thực hoặc token không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Recruiter chưa khởi tạo thông tin doanh nghiệp",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> getOwn(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.success(queries.getOwn(userId));
    }

    @PutMapping("/recruiter/company")
    @Operation(
            summary = "Tạo mới hoặc cập nhật hồ sơ doanh nghiệp",
            description = "Cho phép nhà tuyển dụng cập nhật thông tin tên, mô tả, website, quy mô, logo của công ty",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật hồ sơ công ty thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Dữ liệu đầu vào không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> upsert(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CompanyUpsertRequest request) {
        return ApiResponse.success(commands.upsert(userId, RequestMapper.command(request)));
    }

    @GetMapping("/companies")
    @Operation(
            summary = "Tìm kiếm danh sách công ty công khai",
            description = "Tìm kiếm các công ty đã đăng ký trên hệ thống theo từ khóa, ngành nghề, địa điểm và phân trang"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách kết quả tìm kiếm phân trang")
    })
    public ResponseEntity<Page<CompanySearchResponse>> searchCompanies(
            @Valid @ModelAttribute CompanySearchRequest request) {
        return ResponseEntity.ok(WebMapping.page(queries.searchCompanies(RequestMapper.command(request))));
    }

    @GetMapping("/companies/{id}")
    @Operation(
            summary = "Xem thông tin chi tiết một công ty",
            description = "Tra cứu thông tin công khai của doanh nghiệp theo ID"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chi tiết công ty"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy công ty với ID đã cung cấp",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> getPublic(
            @Parameter(description = "ID của công ty", required = true) @PathVariable UUID id) {
        return ApiResponse.success(queries.getPublic(id));
    }

    @GetMapping("/industries")
    @Operation(
            summary = "Lấy danh mục ngành nghề",
            description = "Danh sách tất cả các ngành nghề kinh doanh/hoạt động kèm số lượng công ty"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách ngành nghề")
    })
    public ApiResponse<List<IndustryResponse>> industries() {
        return ApiResponse.success(catalogs.listIndustries());
    }

    @GetMapping("/industries/{id}")
    @Operation(
            summary = "Lấy chi tiết một ngành nghề",
            description = "Chi tiết ngành nghề theo ID kèm số lượng doanh nghiệp liên kết"
    )
    public ApiResponse<IndustryResponse> getIndustry(
            @Parameter(description = "ID ngành nghề", required = true) @PathVariable Long id) {
        return ApiResponse.success(catalogs.getIndustry(id));
    }

    @GetMapping("/companies/industries")
    @Operation(
            summary = "Lấy danh sách các ngành nghề hiện đang có công ty hoạt động",
            description = "Chỉ trả về các ngành nghề có ít nhất 1 doanh nghiệp trên nền tảng"
    )
    public ApiResponse<List<IndustryResponse>> listIndustriesInCompanies() {
        return ApiResponse.success(catalogs.listIndustriesInCompanies());
    }

    @GetMapping("/locations")
    @Operation(
            summary = "Lấy danh mục địa điểm",
            description = "Danh sách tất cả các tỉnh/thành phố, địa điểm làm việc"
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách địa điểm")
    })
    public ApiResponse<List<LocationResponse>> locations() {
        return ApiResponse.success(catalogs.listLocations());
    }

    @PostMapping("/recruiter/company/verification")
    @Operation(
            summary = "Gửi yêu cầu xác thực doanh nghiệp",
            description = "Nhà tuyển dụng gửi yêu cầu xác minh thông tin doanh nghiệp (chuyển sang trạng thái PENDING)",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Gửi yêu cầu xác thực thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Công ty đã được xác thực hoặc đang chờ duyệt",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_RECRUITER",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Chưa tạo hồ sơ công ty",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> submit(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.success(commands.submitVerification(userId));
    }

    @PatchMapping("/admin/companies/{id}/verification")
    @Operation(
            summary = "Admin duyệt hoặc từ chối yêu cầu xác thực",
            description = "Admin cập nhật trạng thái xác minh doanh nghiệp (VERIFIED hoặc REJECTED)",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Cập nhật quyết định xác thực thành công"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Trạng thái phê duyệt không hợp lệ",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy công ty",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "Công ty đang bị đình chỉ (COMPANY_SUSPENDED)",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<CompanyResponse> decide(
            @Parameter(description = "ID của công ty", required = true) @PathVariable UUID id,
            @Valid @RequestBody VerificationDecisionRequest request) {
        return ApiResponse.success(commands.decideVerification(id, RequestMapper.command(request).status()));
    }

    @GetMapping("/admin/companies")
    @Operation(
            summary = "Admin tra cứu danh sách công ty theo trạng thái xác thực, hoạt động và chủ sở hữu",
            description = "Lấy danh sách các công ty kèm ownerUserId và phân trang để xem xét phê duyệt hoặc đình chỉ",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Danh sách công ty phân trang"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<AdminCompanyPageResponse> listForAdmin(
            @Parameter(description = "Lọc theo trạng thái xác thực (PENDING, VERIFIED, REJECTED)")
            @RequestParam(required = false) VerificationStatus verificationStatus,
            @Parameter(description = "Lọc theo trạng thái hoạt động (ACTIVE, SUSPENDED)")
            @RequestParam(required = false) CompanyStatus status,
            @Parameter(description = "Lọc theo ID tài khoản Recruiter sở hữu công ty")
            @RequestParam(required = false) UUID ownerUserId,
            @Parameter(description = "Tìm kiếm theo tên công ty hoặc mã số thuế")
            @RequestParam(required = false) String q,
            @Parameter(description = "Số trang (bắt đầu từ 0)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Số lượng phần tử mỗi trang") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(queries.listAdminCompanies(verificationStatus, status, ownerUserId, q, page, size));
    }

    @GetMapping("/admin/companies/{id}")
    @Operation(
            summary = "Admin xem chi tiết một công ty (bao gồm cả công ty đang bị đình chỉ và ownerUserId)",
            description = "Tra cứu chi tiết doanh nghiệp phục vụ kiểm duyệt, đình chỉ hoặc truy vết tài khoản Recruiter sở hữu",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Chi tiết công ty kèm ownerUserId"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ROLE_ADMIN",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "Không tìm thấy công ty",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public ApiResponse<AdminCompanyResponse> getAdminDetail(
            @Parameter(description = "ID của công ty", required = true) @PathVariable UUID id) {
        return ApiResponse.success(queries.getAdminById(id));
    }

    @PatchMapping("/admin/companies/{id}/suspend")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Doanh nghiệp đã chuyển sang SUSPENDED, giữ nguyên trạng thái xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Lý do bắt buộc từ 5 đến 500 ký tự sau khi bỏ khoảng trắng đầu/cuối"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ADMIN"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "COMPANY_NOT_FOUND"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "COMPANY_ALREADY_SUSPENDED"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Lỗi lưu trạng thái, lịch sử hoặc sự kiện; giao dịch bị rollback")
    })
    @Operation(
            summary = "Admin đình chỉ hoạt động doanh nghiệp",
            description = "Chuyển trạng thái doanh nghiệp sang SUSPENDED kèm lý do và ghi nhật ký hệ thống",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    public ApiResponse<CompanyResponse> suspendCompany(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody CompanyReasonRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(
                commands.suspendCompany(id, adminId, request.reason(), WebMapping.context(servletRequest)));
    }

    @PatchMapping("/admin/companies/{id}/restore")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "Doanh nghiệp đã chuyển sang ACTIVE, giữ nguyên trạng thái xác thực"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "Lý do bắt buộc từ 5 đến 500 ký tự sau khi bỏ khoảng trắng đầu/cuối"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "Chưa đăng nhập"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "Yêu cầu quyền ADMIN"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "COMPANY_NOT_FOUND"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "409", description = "COMPANY_NOT_SUSPENDED"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "500", description = "Lỗi lưu trạng thái, lịch sử hoặc sự kiện; giao dịch bị rollback")
    })
    @Operation(
            summary = "Admin khôi phục hoạt động doanh nghiệp",
            description = "Chuyển trạng thái doanh nghiệp từ SUSPENDED về ACTIVE, giữ nguyên verificationStatus",
            security = @SecurityRequirement(name = "Bearer Authentication")
    )
    public ApiResponse<CompanyResponse> restoreCompany(
            @PathVariable UUID id,
            @AuthenticationPrincipal UUID adminId,
            @Valid @RequestBody CompanyReasonRequest request,
            HttpServletRequest servletRequest) {
        return ApiResponse.success(
                commands.restoreCompany(id, adminId, request.reason(), WebMapping.context(servletRequest)));
    }
}
