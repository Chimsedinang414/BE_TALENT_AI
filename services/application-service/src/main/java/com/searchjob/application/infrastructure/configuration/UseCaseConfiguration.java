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
    ApplicationAccessPolicy applicationAccessPolicy(ApplicationQueries applications, ProfileGateway profiles) {
        return new ApplicationAccessPolicy(applications, profiles);
    }

    @Bean
    SubmitApplication submitUseCase(ApplicationCommandStore applications, JobGateway jobs, ProfileGateway profiles, ResumeSnapshotGateway storage, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        return new SubmitApplicationInteractor(applications, jobs, profiles, storage, audit, clock, transactions);
    }

    @Bean
    ListCandidateApplications candidateListUseCase(ApplicationQueries applications) {
        return new ListCandidateApplicationsInteractor(applications);
    }

    @Bean
    ListRecruiterApplications recruiterListUseCase(ApplicationQueries applications, ProfileGateway profiles, JobGateway jobs) {
        return new ListRecruiterApplicationsInteractor(applications, profiles, jobs);
    }

    @Bean
    GetRecruiterSummary recruiterSummaryUseCase(ApplicationQueries applications, ProfileGateway profiles) {
        return new GetRecruiterSummaryInteractor(applications, profiles);
    }

    @Bean
    GetRecruiterApplicationTrends recruiterTrendsUseCase(ApplicationQueries applications, ProfileGateway profiles, Clock clock) {
        return new GetRecruiterApplicationTrendsInteractor(applications, profiles, clock);
    }

    @Bean
    GetApplicationDetail detailUseCase(ApplicationAccessPolicy access) {
        return new GetApplicationDetailInteractor(access);
    }

    @Bean
    GetApplicationHistory historyUseCase(ApplicationAccessPolicy access, ApplicationQueries applications) {
        return new GetApplicationHistoryInteractor(access, applications);
    }

    @Bean
    DownloadApplicationResume downloadUseCase(ApplicationAccessPolicy access, ResumeSnapshotGateway storage) {
        return new DownloadApplicationResumeInteractor(access, storage);
    }

    @Bean
    WithdrawApplication withdrawUseCase(ApplicationCommandStore applications, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        return new WithdrawApplicationInteractor(applications, audit, clock, transactions);
    }

    @Bean
    UpdateApplicationStatus updateUseCase(ApplicationCommandStore applications, ProfileGateway profiles, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions, InterviewStore interviews) {
        return new UpdateApplicationStatusInteractor(applications, profiles, audit, clock, transactions, interviews);
    }

    @Bean
    GetApplicationMatchInput matchingInputUseCase(ApplicationQueries applications, ResumeSnapshotGateway storage) {
        return new GetApplicationMatchInputInteractor(applications, storage);
    }
}
