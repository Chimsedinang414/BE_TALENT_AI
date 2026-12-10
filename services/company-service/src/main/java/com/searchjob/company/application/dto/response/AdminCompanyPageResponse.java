package com.searchjob.company.application.dto.response;

import java.util.List;

/** Paginated admin company list response including ownerUserId per company. */
public record AdminCompanyPageResponse(
        List<AdminCompanyResponse> content, int page, int size, long totalElements, int totalPages
) {}
