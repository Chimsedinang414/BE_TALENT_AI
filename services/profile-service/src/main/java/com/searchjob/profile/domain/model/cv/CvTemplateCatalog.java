package com.searchjob.profile.domain.model.cv;

import java.util.List;

/**
 * Versioned catalog of available CV editor templates.
 */
public record CvTemplateCatalog(
        int schemaVersion,
        List<CvTemplateItem> templates
) {
    public CvTemplateCatalog {
        templates = templates == null ? List.of() : List.copyOf(templates);
    }
}
