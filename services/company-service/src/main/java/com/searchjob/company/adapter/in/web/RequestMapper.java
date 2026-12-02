package com.searchjob.company.adapter.in.web;

final class RequestMapper {
    private RequestMapper() {}
    static com.searchjob.company.application.dto.request.LocationUpsertRequest command(com.searchjob.company.adapter.in.web.dto.request.LocationUpsertRequest request) {
        return new com.searchjob.company.application.dto.request.LocationUpsertRequest(request.name(), request.region());
    }
    static com.searchjob.company.application.dto.request.CompanySearchRequest command(com.searchjob.company.adapter.in.web.dto.request.CompanySearchRequest request) {
        var result = new com.searchjob.company.application.dto.request.CompanySearchRequest();
        result.setName(request.getName());
        result.setIndustryId(request.getIndustryId());
        result.setLocationId(request.getLocationId());
        result.setMinSize(request.getMinSize());
        result.setMaxSize(request.getMaxSize());
        result.setPage(request.getPage());
        result.setSize(request.getSize());
        return result;
    }
    static com.searchjob.company.application.dto.request.CompanyUpsertRequest command(com.searchjob.company.adapter.in.web.dto.request.CompanyUpsertRequest request) {
        return new com.searchjob.company.application.dto.request.CompanyUpsertRequest(request.name(), request.description(), request.taxCode(), request.website(), request.companySize(), request.foundedYear(), request.contactEmail(), request.contactPhone(), request.address(), request.locationId(), request.industryId());
    }
    static com.searchjob.company.application.dto.request.CreateReportRequest command(com.searchjob.company.adapter.in.web.dto.request.CreateReportRequest request) {
        return new com.searchjob.company.application.dto.request.CreateReportRequest(request.targetId(), request.targetTitle(), request.reason(), request.description(), request.evidenceUrl());
    }
    static com.searchjob.company.application.dto.request.DocumentDecisionRequest command(com.searchjob.company.adapter.in.web.dto.request.DocumentDecisionRequest request) {
        return new com.searchjob.company.application.dto.request.DocumentDecisionRequest(request.status(), request.rejectionReason());
    }
    static com.searchjob.company.application.dto.request.IndustryUpsertRequest command(com.searchjob.company.adapter.in.web.dto.request.IndustryUpsertRequest request) {
        return new com.searchjob.company.application.dto.request.IndustryUpsertRequest(request.name(), request.description());
    }
    static com.searchjob.company.application.dto.request.ReportResolutionRequest command(com.searchjob.company.adapter.in.web.dto.request.ReportResolutionRequest request) {
        return new com.searchjob.company.application.dto.request.ReportResolutionRequest(request.status(), request.adminNote(), request.action(), request.reason());
    }
    static com.searchjob.company.application.dto.request.VerificationDecisionRequest command(com.searchjob.company.adapter.in.web.dto.request.VerificationDecisionRequest request) {
        return new com.searchjob.company.application.dto.request.VerificationDecisionRequest(request.status());
    }
}
