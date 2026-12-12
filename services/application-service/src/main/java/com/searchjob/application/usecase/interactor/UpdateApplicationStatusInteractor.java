package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.usecase.gateway.InterviewStore;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.boundary.UpdateApplicationStatus;
import com.searchjob.application.usecase.gateway.ApplicationAuditGateway;
import com.searchjob.application.usecase.gateway.ApplicationCommandStore;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.gateway.UnitOfWork;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.time.Clock;
import java.util.UUID;

public final class UpdateApplicationStatusInteractor implements UpdateApplicationStatus {
    private final ApplicationCommandStore applications;
    private final ProfileGateway profiles;
    private final ApplicationAuditGateway audit;
    private final Clock clock;
    private final UnitOfWork transactions;
    private final InterviewStore interviews;

    public UpdateApplicationStatusInteractor(ApplicationCommandStore applications, ProfileGateway profiles, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions, InterviewStore interviews) {
        this.applications = applications;
        this.profiles = profiles;
        this.audit = audit;
        this.clock = clock;
        this.transactions = transactions;
        this.interviews = interviews;
    }

    @Override
    public <R> R execute(Input input, OutputBoundary<ApplicationData, R> output) {
        // Present only after the operation (and any transaction) has completed.
        return output.present(handle(input));
    }

    private ApplicationData handle(Input input) {
        var id = input.id();
        var user = input.user();
        var bearer = input.bearer();
        var request = input.request();
        var correlation = input.correlation();

        UUID company = profiles.ownCompany(bearer);
        return transactions.execute(() -> {
            var app = applications.findById(id).filter(a -> a.getCompanyId().equals(company)).orElseThrow(ApplicationException::notFound);
            String previous = app.getStatus().name();
            String note = request.note();
            String reason = request.directHireReason() == null ? "" : request.directHireReason().strip();
            if (request.directHireConfirmed() || !reason.isEmpty()) {
                if (request.status() != ApplicationStatus.offered || !request.directHireConfirmed() || reason.isEmpty() || reason.length() > 1000)
                    throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "DIRECT_HIRE_CONFIRMATION_REQUIRED", "A direct offer requires explicit confirmation and a reason");
                app.offerDirectly(request.version(), clock.instant());
                note = "[DIRECT_HIRE_CONFIRMED] " + reason;
            } else {
                app.transitionTo(request.status(), request.version(), clock.instant());
                if (request.status() == ApplicationStatus.offered && !interviews.hasCompletedPassed(id))
                    throw new ApplicationException(ApplicationException.Kind.CONFLICT, "INTERVIEW_PASS_REQUIRED", "An offer requires a completed interview with a passed result");
            }
            applications.saveAndFlush(app);
            audit.record(app, previous, user, note, correlation, "application.status_changed");
            return ApplicationData.from(app);
        });
    }
}
