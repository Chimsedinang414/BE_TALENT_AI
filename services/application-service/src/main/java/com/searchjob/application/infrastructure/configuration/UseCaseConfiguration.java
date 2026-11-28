package com.searchjob.application.infrastructure.configuration;

import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.*;
import org.springframework.context.annotation.*;
import java.time.Clock;

/** Composition root. Spring is responsible only for constructing the use cases. */
@Configuration
public class UseCaseConfiguration {
    @Bean
    ApplicationAccessPolicy applicationAccessPolicy(ApplicationStore applications, ProfileGateway profiles) {
        return new ApplicationAccessPolicy(applications, profiles);
    }

    @Bean
    SubmitApplication submitUseCase(ApplicationStore applications, JobGateway jobs, ProfileGateway profiles, ResumeSnapshotGateway storage, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        return new SubmitApplicationInteractor(applications, jobs, profiles, storage, audit, clock, transactions);
    }

    @Bean
    ListCandidateApplications candidateListUseCase(ApplicationStore applications) {
        return new ListCandidateApplicationsInteractor(applications);
    }

    @Bean
    ListRecruiterApplications recruiterListUseCase(ApplicationStore applications, ProfileGateway profiles, JobGateway jobs) {
        return new ListRecruiterApplicationsInteractor(applications, profiles, jobs);
    }

    @Bean
    GetApplicationDetail detailUseCase(ApplicationAccessPolicy access) {
        return new GetApplicationDetailInteractor(access);
    }

    @Bean
    GetApplicationHistory historyUseCase(ApplicationAccessPolicy access, ApplicationStore applications) {
        return new GetApplicationHistoryInteractor(access, applications);
    }

    @Bean
    DownloadApplicationResume downloadUseCase(ApplicationAccessPolicy access, ResumeSnapshotGateway storage) {
        return new DownloadApplicationResumeInteractor(access, storage);
    }

    @Bean
    WithdrawApplication withdrawUseCase(ApplicationStore applications, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        return new WithdrawApplicationInteractor(applications, audit, clock, transactions);
    }

    @Bean
    UpdateApplicationStatus updateUseCase(ApplicationStore applications, ProfileGateway profiles, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        return new UpdateApplicationStatusInteractor(applications, profiles, audit, clock, transactions);
    }

    @Bean
    GetApplicationMatchInput matchingInputUseCase(ApplicationStore applications, ResumeSnapshotGateway storage) {
        return new GetApplicationMatchInputInteractor(applications, storage);
    }
}
