package com.searchjob.profile.domain.model.cv;

/**
 * Visual typography and spacing settings of a CV document or template default.
 */
public record CvDesign(
        String fontFamily,
        int fontSizePx,
        double lineHeight,
        String accentColor,
        int sectionSpacingPx
) {
}
