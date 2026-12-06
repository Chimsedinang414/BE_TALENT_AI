package com.searchjob.profile.application.port.in;

import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;

/**
 * Inbound port for querying built-in CV editor templates.
 */
public interface CvTemplateUseCases {

    CvTemplateCatalog listTemplates();
}
