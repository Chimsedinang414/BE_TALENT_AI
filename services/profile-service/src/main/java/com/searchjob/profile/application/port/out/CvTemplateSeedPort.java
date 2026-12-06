package com.searchjob.profile.application.port.out;

import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;
import com.searchjob.profile.domain.model.cv.CvTemplateItem;

import java.util.Map;
import java.util.Optional;

/**
 * Outbound port providing built-in CV template metadata, localized section headings, and Tiptap seed documents.
 */
public interface CvTemplateSeedPort {

    CvTemplateCatalog getCatalog();

    Optional<CvTemplateItem> findTemplateById(String templateId);

    Optional<Map<String, Object>> findSeedContent(String templateId);

    Map<String, String> getSectionLabels(String locale);
}
