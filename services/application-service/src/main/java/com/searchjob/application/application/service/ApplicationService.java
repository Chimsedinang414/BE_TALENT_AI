package com.searchjob.application.application.service;

import com.searchjob.application.application.model.Commands.*;
import com.searchjob.application.application.model.Responses.*;
import com.searchjob.application.application.model.Actor;
import com.searchjob.application.application.port.in.ApplicationUseCases;
import com.searchjob.application.application.port.out.*;
import com.searchjob.application.domain.*;
import java.time.Clock;
import java.util.*;

public class ApplicationService implements ApplicationUseCases {
    private static final System.Logger log = System.getLogger(ApplicationService.class.getName());
    private final ApplicationStore applications;
    private final JobGateway jobs;
    private final ProfileGateway profiles;
    private final ResumeStoragePort storage;
    private final ApplicationAuditPort audit;
    private final Clock clock;
    private final UnitOfWork transactions;
    public ApplicationService(ApplicationStore applications, JobGateway jobs, ProfileGateway profiles, ResumeStoragePort storage,
            ApplicationAuditPort audit, Clock clock, UnitOfWork transactions) {
        this.applications=applications; this.jobs=jobs; this.profiles=profiles; this.storage=storage;
        this.audit=audit; this.clock=clock; this.transactions=transactions;
    }
    public ApplicationView submit(UUID user, String bearer, Submit request, UUID correlation) {
        if (applications.existsByApplicantIdAndJobId(user, request.jobId()))
            throw new ApplicationException(409, "ALREADY_APPLIED", "You have already applied to this job");
        var status = jobs.status(request.jobId());
        requireAccepting(status.jobId(), request.jobId(), status.accepting());
        var snapshot = jobs.snapshot(request.jobId());
        if (!snapshot.jobId().equals(request.jobId().toString()) || !snapshot.companyId().equals(status.companyId())
                || snapshot.title().isBlank() || snapshot.companyName().isBlank()) throw ApplicationException.unavailable("Job snapshot");
        UUID company;
        try { company = UUID.fromString(snapshot.companyId()); }
        catch (IllegalArgumentException e) { throw ApplicationException.unavailable("Job snapshot"); }
        var resume = profiles.resume(request.resumeId(), user, bearer);
        var candidateSnapshot = profiles.candidateSnapshot(user, bearer);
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
                audit.record(app, null, user, null, correlation, "application.created");
                return ApplicationView.from(app);
            });
        } catch (RuntimeException e) {
            if (!cleanupRegistered[0]) storage.discard(key);
            throw e;
        }
    }
    private static void requireAccepting(String returnedId, UUID requestedId, boolean accepting) {
        if (!requestedId.toString().equals(returnedId)) throw ApplicationException.unavailable("Job Service");
        if (!accepting) throw new ApplicationException(400, "JOB_CLOSED", "Job is not accepting applications");
    }
    public PageData<ApplicationView> candidateList(UUID user, ApplicationStatus status, int page, int size) {
        return applications.list(user, null, null, status, page, size);
    }
    public PageData<ApplicationView> recruiterList(UUID jobId, String bearer, ApplicationStatus status, int page, int size) {
        UUID company = profiles.ownCompany(bearer);
        if (applications.existsByJobId(jobId)) {
            if (!applications.existsByJobIdAndCompanyId(jobId, company)) throw new ApplicationException(404, "JOB_NOT_FOUND", "Job not found");
        } else {
            if (!jobs.status(jobId).companyId().equals(company.toString())) throw new ApplicationException(404, "JOB_NOT_FOUND", "Job not found");
        }
        return applications.list(null, jobId, company, status, page, size);
    }
    private JobApplication readable(UUID id, Actor auth, String bearer) {
        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        UUID user = auth.userId();
        boolean candidate = auth.candidate();
        if (candidate && app.getApplicantId().equals(user)) return app;
        boolean recruiter = auth.recruiter();
        if (recruiter && app.getCompanyId().equals(profiles.ownCompany(bearer))) return app;
        throw ApplicationException.notFound();
    }
    public ApplicationView detail(UUID id, Actor auth, String bearer) { return ApplicationView.from(readable(id, auth, bearer)); }
    public Download download(UUID id, Actor auth, String bearer) { return storage.download(readable(id, auth, bearer)); }
    public List<History> history(UUID id, Actor auth, String bearer) {
        readable(id, auth, bearer);
        return applications.history(id);
    }
    public ApplicationView withdraw(UUID id, UUID user, Withdraw request, UUID correlation) {
        return transactions.execute(() -> {
            var app = applications.findById(id).filter(a -> a.getApplicantId().equals(user)).orElseThrow(ApplicationException::notFound);
            if (app.getStatus() == ApplicationStatus.withdrawn) return ApplicationView.from(app);
            return change(app, ApplicationStatus.withdrawn, request.version(), user, request.reason(), correlation, "application.withdrawn");
        });
    }
    public ApplicationView update(UUID id, UUID user, String bearer, UpdateStatus request, UUID correlation) {
        UUID company = profiles.ownCompany(bearer);
        return transactions.execute(() -> {
            var app = applications.findById(id).filter(a -> a.getCompanyId().equals(company)).orElseThrow(ApplicationException::notFound);
            return change(app, request.status(), request.version(), user, request.note(), correlation, "application.status_changed");
        });
    }
    private ApplicationView change(JobApplication app, ApplicationStatus next, Long expectedVersion, UUID actor, String note, UUID correlation, String event) {
        String previous = app.getStatus().name();
        if (event.equals("application.withdrawn")) app.withdraw(expectedVersion, clock.instant());
        else app.transitionTo(next, expectedVersion, clock.instant());
        applications.saveAndFlush(app);
        audit.record(app, previous, actor, note, correlation, event);
        return ApplicationView.from(app);
    }
    public MatchingInput matchingInput(UUID id) {
        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        return new MatchingInput(app, storage.download(app));
    }
}
