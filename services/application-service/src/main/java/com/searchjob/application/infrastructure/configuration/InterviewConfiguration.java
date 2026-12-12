package com.searchjob.application.infrastructure.configuration;

import com.searchjob.application.usecase.boundary.*;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.interactor.*;
import org.springframework.context.annotation.*;
import java.time.Clock;

@Configuration
public class InterviewConfiguration {
    @Bean InterviewCommands interviewCommands(InterviewStore interviews, ApplicationCommandStore applications,
            ApplicationAuditGateway audit, UnitOfWork transactions, Clock clock) {
        return new InterviewCommandsInteractor(interviews, applications, audit, transactions, clock);
    }
    @Bean InterviewRead interviewRead(InterviewQueries interviews, ApplicationQueries applications) {
        return new InterviewReadInteractor(interviews, applications);
    }
    @Bean InterviewLifecycle interviewLifecycle(InterviewStore interviews, Clock clock) { return new InterviewLifecycle(interviews, clock); }
}
