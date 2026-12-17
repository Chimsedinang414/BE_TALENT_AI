package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.ApplicationException;
import com.searchjob.application.domain.ApplicationStatus;
import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.usecase.boundary.OutputBoundary;
import com.searchjob.application.usecase.boundary.SubmitApplication;
import com.searchjob.application.usecase.gateway.ApplicationAuditGateway;
import com.searchjob.application.usecase.gateway.ApplicationCommandStore;
import com.searchjob.application.usecase.gateway.JobGateway;
import com.searchjob.application.usecase.gateway.ProfileGateway;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.gateway.UnitOfWork;
import com.searchjob.application.usecase.model.UseCaseResults.ApplicationData;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class SubmitApplicationInteractor implements SubmitApplication {
    private static final System.Logger log = System.getLogger(SubmitApplicationInteractor.class.getName());
    private final ApplicationCommandStore applications;
    private final JobGateway jobs;
    private final ProfileGateway profiles;
    private final ResumeSnapshotGateway storage;
    private final ApplicationAuditGateway audit;
    private final Clock clock;
    private final UnitOfWork transactions;

    public SubmitApplicationInteractor(ApplicationCommandStore applications, JobGateway jobs, ProfileGateway profiles, ResumeSnapshotGateway storage, ApplicationAuditGateway audit, Clock clock, UnitOfWork transactions) {
        this.applications = applications;
        this.jobs = jobs;
        this.profiles = profiles;
        this.storage = storage;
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
        var user = input.user();
        var bearer = input.bearer();
        var request = input.request();
        var correlation = input.correlation();

        if (applications.existsByApplicantIdAndJobId(user, request.jobId()))
            throw new ApplicationException(ApplicationException.Kind.CONFLICT, "ALREADY_APPLIED", "You have already applied to this job");
        var status = jobs.status(request.jobId());
        requireAccepting(status.jobId(), request.jobId(), status.accepting());
        var snapshot = jobs.snapshot(request.jobId());
        if (!snapshot.jobId().equals(request.jobId().toString()) || !snapshot.companyId().equals(status.companyId())
                || snapshot.title().isBlank() || snapshot.companyName().isBlank()) throw ApplicationException.unavailable("Job snapshot");
        UUID company;
        try { company = UUID.fromString(snapshot.companyId()); }
        catch (IllegalArgumentException e) { throw ApplicationException.unavailable("Job snapshot"); }
        var profile = profiles.applicationSnapshot(request.resumeId(), user, bearer);
        var resume = profile.resume();
        var candidateSnapshot = profile.candidateSnapshot();
        UUID id = UUID.randomUUID();
        String key = storage.copy(id, user, resume);
        boolean[] cleanupRegistered = {false};
        try {
            // Re-check after remote reads/copy to narrow the job-close race; this is not a distributed lock.
            var latest = jobs.status(request.jobId());
            requireAccepting(latest.jobId(), request.jobId(), latest.accepting());
            if (!snapshot.companyId().equals(latest.companyId())) throw ApplicationException.unavailable("Job ownership");
            return transactions.execute(() -> {
                transactions.afterCompletion(() -> storage.discard(key),
                        () -> log.log(System.Logger.Level.ERROR, "Unknown DB outcome for application {0}; reconcile snapshot {1}", id, key));
                cleanupRegistered[0] = true;
                var app = new JobApplication();
                app.setId(id); app.setApplicantId(user); app.setJobId(request.jobId()); app.setCompanyId(company);
                app.setResumeId(resume.id()); app.setResumeObjectKey(key); app.setResumeFileName(resume.fileName());
                app.setResumeContentType(resume.contentType()); app.setResumeSizeBytes(resume.sizeBytes()); app.setResumeVersion(resume.version());
                app.setJobSnapshot(Map.of("jobId", snapshot.jobId(), "title", snapshot.title(), "companyId", snapshot.companyId(),
                        "companyName", snapshot.companyName(), "location", snapshot.location(), "employmentType", snapshot.employmentType(),
                        "experienceLevel", snapshot.experienceLevel(), "requiredSkills", snapshot.requiredSkills(), "snapshotAt", snapshot.snapshotAt()));
                var candidate = new LinkedHashMap<String,Object>(candidateSnapshot);
                candidate.put("snapshotAt", clock.instant().toString()); app.setApplicantSnapshot(candidate);
                app.setCoverLetter(request.coverLetter()); app.setStatus(ApplicationStatus.submitted);
                app.setCreatedAt(clock.instant()); app.setUpdatedAt(app.getCreatedAt());
                applications.saveAndFlush(app);
                app.setNotificationRecruiterId(latest.recruiterId());
                audit.record(app, null, user, null, correlation, "application.created");
                return ApplicationData.from(app);
            });
        } catch (RuntimeException e) {
            if (!cleanupRegistered[0]) storage.discard(key);
            throw e;
        }
    }

    private static void requireAccepting(String returnedId, UUID requestedId, boolean accepting) {
        if (!requestedId.toString().equals(returnedId)) throw ApplicationException.unavailable("Job Service");
        if (!accepting) throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "JOB_CLOSED", "Job is not accepting applications");
        }
}
