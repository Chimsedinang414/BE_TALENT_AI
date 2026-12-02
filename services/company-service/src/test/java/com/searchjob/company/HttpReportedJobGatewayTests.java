package com.searchjob.company;

import com.searchjob.company.adapter.out.job.HttpReportedJobGateway;
import com.searchjob.company.domain.exception.CompanyException;
import com.searchjob.company.domain.model.ReportJobAction;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;

class HttpReportedJobGatewayTests {
    HttpServer server;
    final JsonMapper mapper = JsonMapper.builder().build();
    UUID job = UUID.randomUUID(), report = UUID.randomUUID(), actor = UUID.randomUUID();
    volatile int status = 200;
    volatile String response;
    AtomicReference<String> token = new AtomicReference<>(), body = new AtomicReference<>();
    HttpReportedJobGateway client;

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/internal/report-jobs/", exchange -> {
            token.set(exchange.getRequestHeaders().getFirst("X-Report-Service-Token"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var out = exchange.getResponseBody()) { out.write(bytes); }
        });
        server.start();
        client = new HttpReportedJobGateway(mapper, "http://127.0.0.1:" + server.getAddress().getPort(),
                "dedicated-token", Duration.ofSeconds(2));
    }
    @AfterEach void stop() { server.stop(0); }

    @Test void forwardsServiceCredentialAndReadsSnapshot() {
        response = mapper.writeValueAsString(Map.of("jobId", job, "title", "Posting", "content", "{\"title\":\"Posting\"}"));
        assertThat(client.snapshot(job).title()).isEqualTo("Posting");
        assertThat(token.get()).isEqualTo("dedicated-token");
    }
    @Test void readsRealJobLogShapeWithExtraFieldsAndValidatesIdentity() {
        var data = new HashMap<String, Object>();
        data.put("id", UUID.randomUUID()); data.put("jobPostId", job); data.put("reportId", report);
        data.put("actorId", actor); data.put("action", "HIDE"); data.put("reason", "Fraud confirmed");
        data.put("createdAt", Instant.now().toString()); data.put("jobSnapshot", "{}");
        data.put("oldStatus", "ACTIVE"); data.put("newStatus", "HIDDEN");
        response = mapper.writeValueAsString(data);
        assertThat(client.moderate(job, report, actor, ReportJobAction.HIDE, "Fraud confirmed").reportId()).isEqualTo(report);
        assertThat(mapper.readTree(body.get()).path("actorId").asText()).isEqualTo(actor.toString());
        data.put("reportId", UUID.randomUUID());
        response = mapper.writeValueAsString(data);
        assertThatThrownBy(() -> client.moderate(job, report, actor, ReportJobAction.HIDE, "Fraud confirmed"))
                .isInstanceOf(CompanyException.class).extracting(e -> ((CompanyException)e).getCode()).isEqualTo("JOB_MODERATION_UNAVAILABLE");
    }
    @Test void unavailableMalformedAndNotFoundResponsesAreNeverSuccess() {
        status = 503; response = "{}";
        assertThatThrownBy(() -> client.snapshot(job)).isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException)e).getCode()).isEqualTo("JOB_MODERATION_UNAVAILABLE");
        status = 200; response = "invalid JSON";
        assertThatThrownBy(() -> client.snapshot(job)).isInstanceOf(CompanyException.class);
        status = 404; response = "{}";
        assertThatThrownBy(() -> client.snapshot(job)).isInstanceOf(CompanyException.class)
                .extracting(e -> ((CompanyException)e).getCode()).isEqualTo("JOB_NOT_FOUND");
    }
    @Test void missingCredentialFailsBeforeMakingRequest() {
        var unconfigured = new HttpReportedJobGateway(mapper, "http://127.0.0.1:" + server.getAddress().getPort(),
                "", Duration.ofSeconds(2));
        assertThatThrownBy(() -> unconfigured.snapshot(job)).isInstanceOf(CompanyException.class);
        assertThat(token.get()).isNull();
    }
}
