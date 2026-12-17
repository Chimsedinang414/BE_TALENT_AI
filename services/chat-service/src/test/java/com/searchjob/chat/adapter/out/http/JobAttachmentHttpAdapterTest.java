package com.searchjob.chat.adapter.out.http;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.AttachedJob;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class JobAttachmentHttpAdapterTest {
    @Test
    void acceptsOnlyPublishedUnexpiredJobsFromTheSendersCompany() {
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        var clock = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
        var jobs = new JobAttachmentHttpAdapter(builder, clock, "http://jobs");
        String url = "http://jobs/api/v1/jobs/job";
        String valid = """
                {"code":200,"data":{"jobPostId":"job","companyId":"company","title":"Developer",
                "description":"extra","deadline":"2027-01-01T00:00:00Z"}}
                """;
        server.expect(requestTo(url)).andRespond(withSuccess(valid, MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess(valid, MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withSuccess(valid.replace("2027", "2025"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(url)).andRespond(withResourceNotFound());
        server.expect(requestTo(url)).andRespond(withServerError());
        assertThat(jobs.verifyPublished("job", "company")).isEqualTo(new AttachedJob("job", "Developer"));
        for (String company : new String[]{"foreign", "company", "company"}) {
            assertThatThrownBy(() -> jobs.verifyPublished("job", company)).isInstanceOfSatisfying(
                    ChatDomainException.class, ex -> assertThat(ex.errorCode()).isEqualTo(ChatErrorCode.INVALID_JOB_ATTACHMENT));
        }
        assertThatThrownBy(() -> jobs.verifyPublished("job", "company")).isInstanceOfSatisfying(
                ChatDomainException.class, ex -> assertThat(ex.errorCode()).isEqualTo(ChatErrorCode.UPSTREAM_UNAVAILABLE));
        server.verify();
    }
}
