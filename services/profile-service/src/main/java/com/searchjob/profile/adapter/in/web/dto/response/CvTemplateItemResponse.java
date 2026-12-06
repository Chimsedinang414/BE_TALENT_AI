package com.searchjob.profile.adapter.in.web.dto.response;

import java.util.List;

/**
 * Response DTO representing a single CV template entry in the catalog.
 */
public record CvTemplateItemResponse(
        String id,
        String name,
        String previewAssetKey,
        List<String> supportedLocales,
        CvDesignResponse defaultDesign
) {
}
