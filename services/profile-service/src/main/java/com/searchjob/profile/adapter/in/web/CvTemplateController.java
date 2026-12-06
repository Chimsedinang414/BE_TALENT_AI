package com.searchjob.profile.adapter.in.web;

import com.searchjob.profile.adapter.in.web.dto.response.CvErrorResponse;
import com.searchjob.profile.adapter.in.web.mapper.CvWebMapper;
import com.searchjob.profile.application.port.in.CvTemplateUseCases;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Inbound REST adapter exposing built-in CV editor templates.
 */
@RestController
@RequestMapping("/api/v1/cv-templates")
@Tag(name = "CV Editor Templates", description = "Danh sách mẫu thiết kế CV cho trình soạn thảo CV")
@SecurityRequirement(name = "Bearer Authentication")
@ApiResponse(
        responseCode = "401",
        description = "Chưa xác thực hoặc token không hợp lệ",
        content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
@ApiResponse(
        responseCode = "403",
        description = "Yêu cầu quyền ROLE_CANDIDATE",
        content = @Content(schema = @Schema(implementation = CvErrorResponse.class)))
public class CvTemplateController {

    private final CvTemplateUseCases cvTemplateUseCases;
    private final CvWebMapper cvWebMapper;

    @Autowired
    public CvTemplateController(CvTemplateUseCases cvTemplateUseCases, CvWebMapper cvWebMapper) {
        this.cvTemplateUseCases = cvTemplateUseCases;
        this.cvWebMapper = cvWebMapper;
    }

    public CvTemplateController(CvTemplateUseCases cvTemplateUseCases) {
        this(cvTemplateUseCases, new CvWebMapper());
    }

    @Operation(
            summary = "Lấy danh mục template CV editor",
            description = "Trả về phiên bản schema và danh sách mẫu thiết kế CV tích hợp sẵn cùng cấu hình giao diện mặc định."
    )
    @ApiResponse(responseCode = "200", description = "Lấy danh mục template thành công")
    @GetMapping
    public Map<String, Object> listTemplates() {
        return cvWebMapper.envelope(cvWebMapper.toTemplateCatalogResponse(cvTemplateUseCases.listTemplates()));
    }
}
