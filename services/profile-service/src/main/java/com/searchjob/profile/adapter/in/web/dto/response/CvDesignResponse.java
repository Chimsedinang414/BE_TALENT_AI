package com.searchjob.profile.adapter.in.web.dto.response;

/**
 * Response DTO for template default visual design settings.
 */
public record CvDesignResponse(
        String fontFamily,
        int fontSizePx,
        double lineHeight,
        String accentColor,
        int sectionSpacingPx
) {
}
