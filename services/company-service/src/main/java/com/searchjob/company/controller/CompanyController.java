package com.searchjob.company.controller;

import com.searchjob.company.dto.request.CompanySearchRequest;
import com.searchjob.company.dto.request.CompanyUpsertRequest;
import com.searchjob.company.dto.request.VerificationDecisionRequest;
import com.searchjob.company.dto.response.*;
import com.searchjob.company.service.CompanyService;
import com.searchjob.company.service.CompanyImageService;
import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;
import com.searchjob.company.entity.VerificationStatus;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class CompanyController {
    private final CompanyService service;
    private final CompanyImageService imageService;

    public CompanyController(CompanyService service, CompanyImageService imageService) {
        this.service = service;
        this.imageService = imageService;
    }

    @PostMapping(value = "/recruiter/company/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResponse<CompanyResponse> uploadLogo(@AuthenticationPrincipal UUID userId,
                                            @RequestParam("file") MultipartFile file) {
        return ApiResponse.success(imageService.uploadLogo(userId, file));
    }

    @PostMapping(value = "/recruiter/company/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ApiResponse<CompanyResponse> uploadCover(@AuthenticationPrincipal UUID userId,
                                             @RequestParam("file") MultipartFile file) {
        return ApiResponse.success(imageService.uploadCover(userId, file));
    }

    @GetMapping("/recruiter/company")
    ApiResponse<CompanyResponse> getOwn(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.success(service.getOwn(userId));
    }


    @PutMapping("/recruiter/company")
    ApiResponse<CompanyResponse> upsert(@AuthenticationPrincipal UUID userId,
                                       @Valid @RequestBody CompanyUpsertRequest request) {
        return ApiResponse.success(service.upsert(userId, request));
    }

    @GetMapping("/companies")
    public ResponseEntity<Page<CompanySearchResponse>> searchCompanies(@Valid @ModelAttribute CompanySearchRequest request) {
        return ResponseEntity.ok(
                service.searchCompanies(request)
        );
    }

    @GetMapping("/companies/{id}")
    ApiResponse<CompanyResponse> getPublic(@PathVariable UUID id) {
        return ApiResponse.success(service.getPublic(id));
    }

    @GetMapping("/industries")
    ApiResponse<List<IndustryResponse>> industries() {
        return ApiResponse.success(service.listIndustries());
    }

    @GetMapping("/locations")
    ApiResponse<List<LocationResponse>> locations() {
        return ApiResponse.success(service.listLocations());
    }

    @PostMapping("/recruiter/company/verification")
    ApiResponse<CompanyResponse> submit(@AuthenticationPrincipal UUID userId) {
        return ApiResponse.success(service.submitVerification(userId));
    }

    @PatchMapping("/admin/companies/{id}/verification")
    ApiResponse<CompanyResponse> decide(@PathVariable UUID id,
                                       @Valid @RequestBody VerificationDecisionRequest request) {
        return ApiResponse.success(service.decideVerification(id, request.status()));
    }

    @GetMapping("/admin/companies")
    ApiResponse<CompanyPageResponse> listForAdmin(
            @RequestParam(required = false) VerificationStatus verificationStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success(service.listForAdmin(verificationStatus, page, size));
    }
}
