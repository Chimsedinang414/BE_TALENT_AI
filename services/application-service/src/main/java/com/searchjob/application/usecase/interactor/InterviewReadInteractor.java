package com.searchjob.application.usecase.interactor;

import com.searchjob.application.domain.Interview;
import com.searchjob.application.usecase.boundary.InterviewRead;
import com.searchjob.application.usecase.gateway.*;
import com.searchjob.application.usecase.model.InterviewModels.*;
import java.util.*;

public final class InterviewReadInteractor implements InterviewRead {
    private final InterviewQueries interviews;
    private final ApplicationQueries applications;
    public InterviewReadInteractor(InterviewQueries interviews, ApplicationQueries applications) { this.interviews = interviews; this.applications = applications; }
    public Interview detail(Caller caller, UUID id) {
        return interviews.find(id).filter(i -> caller.recruiter() ? i.companyId().equals(caller.companyId())
                : i.applicantId().equals(caller.userId()) && i.invitationStatus() != Interview.InvitationStatus.draft).orElseThrow(Interview::notFound);
    }
    public Page list(Caller caller, Filter filter) {
        if (filter.page() < 1 || filter.page() > 10000 || filter.pageSize() < 1 || filter.pageSize() > 100
                || filter.from() != null && filter.to() != null && !filter.to().isAfter(filter.from())) throw Interview.invalid("Invalid date range or pagination");
        return interviews.list(caller, filter);
    }
    public List<History> history(Caller caller, UUID id) {
        if (!caller.recruiter()) throw Interview.notFound();
        detail(caller, id);
        return interviews.history(id);
    }
    public List<Interview> applicationInterviews(Caller caller, UUID applicationId) {
        if (!caller.recruiter()) throw Interview.notFound();
        applications.findById(applicationId).filter(a -> a.data().companyId().equals(caller.companyId())).orElseThrow(Interview::notFound);
        return interviews.applicationInterviews(caller, applicationId);
    }
}
