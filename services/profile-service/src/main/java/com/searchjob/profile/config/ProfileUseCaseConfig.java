package com.searchjob.profile.config;

import com.searchjob.profile.application.port.in.CertificateUseCases;
import com.searchjob.profile.application.port.in.ApplicationProfileUseCase;
import com.searchjob.profile.application.port.in.CvDocumentUseCases;
import com.searchjob.profile.application.port.in.CvTemplateUseCases;
import com.searchjob.profile.application.port.in.EducationUseCases;
import com.searchjob.profile.application.port.in.ExperienceUseCases;
import com.searchjob.profile.application.port.in.ProfileUseCases;
import com.searchjob.profile.application.port.in.ResumeUseCases;
import com.searchjob.profile.application.port.out.AuthAvatarSyncPort;
import com.searchjob.profile.application.port.out.CertificatePersistencePort;
import com.searchjob.profile.application.port.out.CvAssetPersistencePort;
import com.searchjob.profile.application.port.out.CvAssetStoragePort;
import com.searchjob.profile.application.port.out.CvDocumentPersistencePort;
import com.searchjob.profile.application.port.out.CvTemplateSeedPort;
import com.searchjob.profile.application.port.out.EducationPersistencePort;
import com.searchjob.profile.application.port.out.ExperiencePersistencePort;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.application.port.out.ProfilePersistencePort;
import com.searchjob.profile.application.port.out.ResumePersistencePort;
import com.searchjob.profile.application.service.CertificateApplicationService;
import com.searchjob.profile.application.service.ApplicationProfileService;
import com.searchjob.profile.application.service.CvDocumentApplicationService;
import com.searchjob.profile.application.service.CvTemplateApplicationService;
import com.searchjob.profile.application.service.EducationApplicationService;
import com.searchjob.profile.application.service.ExperienceApplicationService;
import com.searchjob.profile.application.service.ProfileApplicationService;
import com.searchjob.profile.application.service.ResumeApplicationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Composition root wiring pure Java application use-case implementations with outbound adapters.
 */
@Configuration
public class ProfileUseCaseConfig {

    @Bean
    public ApplicationProfileUseCase applicationProfileUseCase(
            ProfileUseCases profiles, ResumeUseCases resumes, EducationUseCases educations,
            ExperienceUseCases experiences, CertificateUseCases certificates) {
        return new ApplicationProfileService(
                profiles, resumes, educations, experiences, certificates);
    }

    @Bean
    public ProfileUseCases profileUseCases(
            ProfilePersistencePort profilePersistencePort,
            ObjectProvider<MediaStoragePort> mediaStorageProvider,
            ObjectProvider<AuthAvatarSyncPort> authAvatarSyncProvider) {
        return new ProfileApplicationService(
                profilePersistencePort,
                mediaStorageProvider.getIfAvailable(),
                authAvatarSyncProvider.getIfAvailable());
    }

    @Bean
    public EducationUseCases educationUseCases(EducationPersistencePort educationPersistencePort) {
        return new EducationApplicationService(educationPersistencePort);
    }

    @Bean
    public ExperienceUseCases experienceUseCases(ExperiencePersistencePort experiencePersistencePort) {
        return new ExperienceApplicationService(experiencePersistencePort);
    }

    @Bean
    public CertificateUseCases certificateUseCases(
            CertificatePersistencePort certificatePersistencePort,
            ObjectProvider<MediaStoragePort> mediaStorageProvider) {
        return new CertificateApplicationService(certificatePersistencePort, mediaStorageProvider.getIfAvailable());
    }

    @Bean
    public ResumeUseCases resumeUseCases(
            ResumePersistencePort resumePersistencePort,
            ObjectProvider<MediaStoragePort> mediaStorageProvider) {
        return new ResumeApplicationService(resumePersistencePort, mediaStorageProvider.getIfAvailable());
    }

    @Bean
    public CvTemplateUseCases cvTemplateUseCases(CvTemplateSeedPort seedPort) {
        return new CvTemplateApplicationService(seedPort);
    }

    @Bean
    public CvDocumentUseCases cvDocumentUseCases(
            CvTemplateSeedPort seedPort,
            CvDocumentPersistencePort documentPersistencePort,
            CvAssetPersistencePort assetPersistencePort,
            ObjectProvider<CvAssetStoragePort> assetStorageProvider) {
        return new CvDocumentApplicationService(
                seedPort,
                documentPersistencePort,
                assetPersistencePort,
                assetStorageProvider.getIfAvailable());
    }
}
