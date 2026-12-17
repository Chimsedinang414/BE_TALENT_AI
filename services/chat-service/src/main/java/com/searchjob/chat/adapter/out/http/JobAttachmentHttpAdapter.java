package com.searchjob.chat.adapter.out.http;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.port.out.JobAttachmentPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Instant;

@Component
public class JobAttachmentHttpAdapter implements JobAttachmentPort {
    private final RestClient jobs;
    private final Clock clock;

    public JobAttachmentHttpAdapter(RestClient.Builder builder, Clock clock,
                                    @Value("${chat.upstream.jobs-service-url}") String baseUrl) {
        this.jobs = builder.clone().baseUrl(baseUrl).build();
        this.clock = clock;
    }

    private record PublicJob(String jobPostId, String companyId, String title, Instant deadline) {}
    private record Response(PublicJob data) {}

    @Override
    public AttachedJob verifyPublished(String jobId, String companyId) {
        try {
            // The public endpoint also excludes hidden, draft and closed postings.
            Response response = jobs.get().uri("/api/v1/jobs/{id}", jobId).retrieve().body(Response.class);
            PublicJob job = response == null ? null : response.data();
            if (job == null || !jobId.equals(job.jobPostId()) || !companyId.equals(job.companyId())
                    || job.title() == null || job.title().isBlank()
                    || job.deadline() == null || !job.deadline().isAfter(clock.instant())) throw invalidJob();
            return new AttachedJob(jobId, job.title());
        } catch (RestClientException ex) {
            if (ex instanceof RestClientResponseException error && error.getStatusCode().value() == 404) {
                throw invalidJob();
            }
            throw new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE, "Chưa xác minh được tin tuyển dụng");
        }
    }

    private static ChatDomainException invalidJob() {
        return new ChatDomainException(ChatErrorCode.INVALID_JOB_ATTACHMENT,
                "Chỉ được đính kèm tin còn tuyển của doanh nghiệp");
    }
}
