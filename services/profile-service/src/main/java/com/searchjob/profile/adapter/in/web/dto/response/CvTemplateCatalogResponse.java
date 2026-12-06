package com.searchjob.profile.adapter.in.web.dto.response;

import java.util.List;

/**
 * Response DTO for the built-in CV template catalog.
 */
public record CvTemplateCatalogResponse(
        int schemaVersion,
        List<CvTemplateItemResponse> items
) {
}
