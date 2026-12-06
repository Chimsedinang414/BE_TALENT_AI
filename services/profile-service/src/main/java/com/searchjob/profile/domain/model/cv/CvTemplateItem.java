package com.searchjob.profile.domain.model.cv;

import java.util.List;

/**
 * Metadata entry for a built-in CV template in the template catalog.
 */
public record CvTemplateItem(
        String id,
        String name,
        String previewAssetKey,
        List<String> supportedLocales,
        CvDesign defaultDesign
) {
    public CvTemplateItem {
        supportedLocales = supportedLocales == null ? List.of() : List.copyOf(supportedLocales);
    }
}
