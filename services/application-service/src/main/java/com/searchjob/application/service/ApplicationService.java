package com.searchjob.application.service;

import com.searchjob.application.client.*;
import com.searchjob.application.dto.Requests.*;
import com.searchjob.application.dto.Responses.*;
import com.searchjob.application.entity.*;
import com.searchjob.application.exception.ApplicationException;
import com.searchjob.application.repository.ApplicationRepository;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;
import org.slf4j.*;
import tools.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.*;

@Service
public class ApplicationService {
    private static final Logger log = LoggerFactory.getLogger(ApplicationService.class);
    private final ApplicationRepository applications;
    private final JobClient jobs;
    private final ProfileCompanyClient profiles;
    private final ResumeStorage storage;
    private final ApplicationAudit audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final ObjectMapper mapper;
    private final TransactionTemplate transactions;
    public ApplicationService(ApplicationRepository applications, JobClient jobs, ProfileCompanyClient profiles, ResumeStorage storage,
            ApplicationAudit audit, JdbcTemplate jdbc, Clock clock, ObjectMapper mapper, PlatformTransactionManager manager) {
        this.applications=applications; this.jobs=jobs; this.profiles=profiles; this.storage=storage;
        this.audit=audit; this.jdbc=jdbc; this.clock=clock; this.mapper=mapper; transactions = new TransactionTemplate(manager);
    }
    public ApplicationView submit(UUID user, String bearer, Submit request, UUID correlation) {
        if (applications.existsByApplicantIdAndJobId(user, request.jobId()))
            throw new ApplicationException(409, "ALREADY_APPLIED", "You have already applied to this job");
        var status = jobs.status(request.jobId());
        requireAccepting(status.getJobId(), request.jobId(), status.getIsAccepting());
        var snapshot = jobs.snapshot(request.jobId());
        if (!snapshot.getJobId().equals(request.jobId().toString()) || !snapshot.getCompanyId().equals(status.getCompanyId())
                || snapshot.getTitle().isBlank() || snapshot.getCompanyName().isBlank()) throw ApplicationException.unavailable("Job snapshot");
        UUID company;
        try { company = UUID.fromString(snapshot.getCompanyId()); }
        catch (IllegalArgumentException e) { throw ApplicationException.unavailable("Job snapshot"); }
        var resume = profiles.resume(request.resumeId(), user, bearer);
        var profile = profiles.profile(user, bearer);
        var details = profiles.candidateDetails(user, bearer);
        UUID id = UUID.randomUUID();
        String key = storage.copy(id, user, resume);
        boolean[] cleanupRegistered = {false};
        try {
            // Re-check after remote reads/copy to narrow the job-close race; this is not a distributed lock.
            var latest = jobs.status(request.jobId());
            requireAccepting(latest.getJobId(), request.jobId(), latest.getIsAccepting());
            if (!snapshot.getCompanyId().equals(latest.getCompanyId())) throw ApplicationException.unavailable("Job ownership");
            return transactions.execute(tx -> {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int completion) {
                        if (completion == STATUS_ROLLED_BACK) storage.discard(key);
                        else if (completion == STATUS_UNKNOWN) log.error("Unknown DB outcome for application {}; reconcile snapshot {}", id, key);
                    }
                });
                cleanupRegistered[0] = true;
                var app = new JobApplication();
                app.setId(id); app.setApplicantId(user); app.setJobId(request.jobId()); app.setCompanyId(company);
                app.setResumeId(resume.id()); app.setResumeObjectKey(key); app.setResumeFileName(resume.fileName());
                app.setResumeContentType(resume.contentType()); app.setResumeSizeBytes(resume.sizeBytes()); app.setResumeVersion(resume.version());
                app.setJobSnapshot(Map.of("jobId", snapshot.getJobId(), "title", snapshot.getTitle(), "companyId", snapshot.getCompanyId(),
                        "companyName", snapshot.getCompanyName(), "location", snapshot.getLocation(), "employmentType", snapshot.getEmploymentType(),
                        "experienceLevel", snapshot.getExperienceLevel(), "requiredSkills", snapshot.getRequiredSkillsList(), "snapshotAt", snapshot.getSnapshotAt()));
                var candidate = new LinkedHashMap<String,Object>();
                candidate.put("userId", user.toString()); candidate.put("fullName", profile.fullName()); candidate.put("email", profile.email());
                candidate.put("phone", profile.phone()); candidate.put("headline", profile.headline());
                candidate.put("avatarUrl", profile.avatarUrl());
                candidate.put("skills", profile.skills() == null ? List.of() : profile.skills()); candidate.put("yearsOfExperience", profile.yearsOfExperience());
                // Store plain JSON values so Hibernate's JSONB dirty check survives a serialization round trip.
                candidate.put("educations", mapper.convertValue(details.educations(), List.class));
                candidate.put("experiences", mapper.convertValue(details.experiences(), List.class));
                candidate.put("certificates", mapper.convertValue(details.certificates(), List.class));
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
        Specification<JobApplication> spec = (r,q,c) -> c.equal(r.get("applicantId"), user);
        return list(spec, status, page, size);
    }
    public PageData<ApplicationView> recruiterList(UUID jobId, String bearer, ApplicationStatus status, int page, int size) {
        UUID company = profiles.ownCompany(bearer);
        if (applications.existsByJobId(jobId)) {
            if (!applications.existsByJobIdAndCompanyId(jobId, company)) throw new ApplicationException(404, "JOB_NOT_FOUND", "Job not found");
        } else {
            if (!jobs.status(jobId).getCompanyId().equals(company.toString())) throw new ApplicationException(404, "JOB_NOT_FOUND", "Job not found");
        }
        Specification<JobApplication> spec = (r,q,c) -> c.and(c.equal(r.get("jobId"), jobId), c.equal(r.get("companyId"), company));
        return list(spec, status, page, size);
    }
    private PageData<ApplicationView> list(Specification<JobApplication> spec, ApplicationStatus status, int page, int size) {
        if (status != null) spec = spec.and((r,q,c) -> c.equal(r.get("status"), status));
        return PageData.from(applications.findAll(spec, PageRequest.of(page, size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")))).map(ApplicationView::from));
    }
    private JobApplication readable(UUID id, Authentication auth, String bearer) {
        var app = applications.findById(id).orElseThrow(ApplicationException::notFound);
        UUID user = (UUID) auth.getPrincipal();
        boolean candidate = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CANDIDATE"));
        if (candidate && app.getApplicantId().equals(user)) return app;
        boolean recruiter = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_RECRUITER"));
        if (recruiter && app.getCompanyId().equals(profiles.ownCompany(bearer))) return app;
        throw ApplicationException.notFound();
    }
    public ApplicationView detail(UUID id, Authentication auth, String bearer) { return ApplicationView.from(readable(id, auth, bearer)); }
    public Download download(UUID id, Authentication auth, String bearer) { return storage.download(readable(id, auth, bearer)); }
    public List<History> history(UUID id, Authentication auth, String bearer) {
        readable(id, auth, bearer);
        return jdbc.query("SELECT * FROM application.status_history WHERE application_id=? ORDER BY application_version",
                (rs, row) -> new History(rs.getObject("id", UUID.class), rs.getString("previous_status"), rs.getString("new_status"),
                        rs.getObject("changed_by", UUID.class), rs.getString("note"), rs.getTimestamp("created_at").toInstant(), rs.getLong("application_version")), id);
    }
    public ApplicationView withdraw(UUID id, UUID user, Withdraw request, UUID correlation) {
        return transactions.execute(tx -> {
            var app = applications.findById(id).filter(a -> a.getApplicantId().equals(user)).orElseThrow(ApplicationException::notFound);
            if (app.getStatus() == ApplicationStatus.withdrawn) return ApplicationView.from(app);
            version(app, request.version());
            if (!app.getStatus().canWithdraw()) throw new ApplicationException(409, "INVALID_TRANSITION", "This application cannot be withdrawn");
            return change(app, ApplicationStatus.withdrawn, user, request.reason(), correlation, "application.withdrawn");
        });
    }
    public ApplicationView update(UUID id, UUID user, String bearer, UpdateStatus request, UUID correlation) {
        UUID company = profiles.ownCompany(bearer);
        return transactions.execute(tx -> {
            var app = applications.findById(id).filter(a -> a.getCompanyId().equals(company)).orElseThrow(ApplicationException::notFound);
            version(app, request.version());
            if (!app.getStatus().canTransitionTo(request.status())) throw new ApplicationException(409, "INVALID_TRANSITION", "Invalid application status transition");
            return change(app, request.status(), user, request.note(), correlation, "application.status_changed");
        });
    }
    private ApplicationView change(JobApplication app, ApplicationStatus next, UUID actor, String note, UUID correlation, String event) {
        String previous = app.getStatus().name();
        app.setStatus(next); app.setUpdatedAt(clock.instant()); applications.saveAndFlush(app);
        audit.record(app, previous, actor, note, correlation, event);
        return ApplicationView.from(app);
    }
    private static void version(JobApplication app, Long expected) {
        if (!Objects.equals(app.getVersion(), expected)) throw new ApplicationException(409, "STALE_VERSION", "Application changed; reload before retrying");
    }
}
