package com.searchjob.application.infrastructure.persistence;

import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.usecase.gateway.ApplicationAuditGateway;
import com.searchjob.application.usecase.interactor.InterviewLifecycle;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import java.util.UUID;

/** Adds lifecycle coordination without changing existing application workflow constructors. */
@Component
@Primary
public final class InterviewAwareApplicationAudit implements ApplicationAuditGateway {
    private final ApplicationAudit delegate;
    private final InterviewLifecycle lifecycle;
    public InterviewAwareApplicationAudit(ApplicationAudit delegate, InterviewLifecycle lifecycle) { this.delegate = delegate; this.lifecycle = lifecycle; }
    public void record(JobApplication application, String previous, UUID actor, String note, UUID correlation, String type) {
        delegate.record(application, previous, actor, note, correlation, type);
        lifecycle.applicationChanged(application, actor, correlation);
    }
}
