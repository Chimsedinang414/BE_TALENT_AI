package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.CvTemplateUseCases;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.domain.model.cv.CvTemplateCatalog;

/**
 * Pure Java application service exposing the built-in CV template catalog.
 */
public class CvTemplateApplicationService implements CvTemplateUseCases {

    private final CvTemplateSeedPort seedPort;

    public CvTemplateApplicationService(CvTemplateSeedPort seedPort) {
        this.seedPort = seedPort;
    }

    @Override
    public CvTemplateCatalog listTemplates() {
        return seedPort.getCatalog();
    }
}
