package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.boundary.WithdrawApplication;
import com.searchjob.application.usecase.gateway.ApplicationAuditGateway;
import com.searchjob.application.usecase.gateway.ApplicationCommandStore;
import com.searchjob.application.usecase.gateway.UnitOfWork;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.time.Clock;

public final class WithdrawApplicationInteractor implements WithdrawApplication {
    private final ApplicationCommandStore applications;
    private final ApplicationAuditGateway audit;
    private final Clock clock;
    private final UnitOfWork transactions;

    public WithdrawApplicationInteractor(ApplicationCommandStore applications, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        this.applications = applications;
        this.audit = audit;
        this.clock = clock;
        this.transactions = transactions;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<ApplicationData, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private ApplicationData handle(Input input) {
        var id = input.id();
        var user = input.user();
        var request = input.request();
        var correlation = input.correlation();

        return transactions.execute(() -> {
            var app = applications.findById(id).filter(a -> a.getApplicantId().equals(user)).orElseThrow(ApplicationException::notFound);
            if (app.getStatus() == ApplicationStatus.withdrawn) return ApplicationData.from(app);
            String previous = app.getStatus().name();
            app.withdraw(request.version(), clock.instant());
            applications.saveAndFlush(app);
            audit.record(app, previous, user, request.reason(), correlation, "application.withdrawn");
            return ApplicationData.from(app);
        });
    }
}
