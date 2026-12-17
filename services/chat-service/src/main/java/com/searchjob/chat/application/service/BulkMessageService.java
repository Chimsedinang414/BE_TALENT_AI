package com.searchjob.chat.application.service;

import com.searchjob.chat.application.support.MessageContentSanitizer;
import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.model.ApplicationContext;
import com.searchjob.chat.domain.model.AttachedJob;
import com.searchjob.chat.domain.port.in.BulkMessageUseCase;
import com.searchjob.chat.domain.port.out.ApplicationVerificationPort;
import com.searchjob.chat.domain.port.out.BulkRequestPort;
import com.searchjob.chat.domain.port.out.ChatRateLimitPort;
import com.searchjob.chat.domain.port.out.CompanyScopePort;
import com.searchjob.chat.domain.port.out.JobAttachmentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class BulkMessageService implements BulkMessageUseCase, AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(BulkMessageService.class);
    private final ChatApplicationService chat;
    private final ApplicationVerificationPort verifier;
    private final CompanyScopePort scope;
    private final ChatRateLimitPort quota;
    private final JobAttachmentPort jobs;
    private final BulkRequestPort requests;
    private final Clock clock;
    // Shared across requests. Never launch 50 simultaneous calls to application-service.
    private final ExecutorService workers = Executors.newFixedThreadPool(5, Thread.ofVirtual().factory());

    public BulkMessageService(ChatApplicationService chat, ApplicationVerificationPort verifier,
                              CompanyScopePort scope, ChatRateLimitPort quota, JobAttachmentPort jobs,
                              BulkRequestPort requests, Clock clock) {
        this.chat = chat;
        this.verifier = verifier;
        this.scope = scope;
        this.quota = quota;
        this.jobs = jobs;
        this.requests = requests;
        this.clock = clock;
    }

    @Override
    public Result send(Command cmd) {
        if (!cmd.recruiter()) throw forbidden();
        String company = scope.companyFor(cmd.recruiterId());
        if (company == null || company.isBlank()) throw forbidden();
        if (cmd.applicationIds() == null || cmd.applicationIds().isEmpty() || cmd.applicationIds().size() > 50) {
            throw new ChatDomainException(ChatErrorCode.VALIDATION_FAILED, "Chọn từ 1 đến 50 đơn ứng tuyển");
        }
        String content = MessageContentSanitizer.sanitizeMessageContent(cmd.content());
        String key = company + ":" + cmd.recruiterId() + ":" + cmd.clientRequestId();
        String fingerprint = digest(String.join(",", cmd.applicationIds()) + "|" + cmd.attachedJobId() + "|" + content);
        var previous = requests.replay(key, fingerprint, clock.instant());
        if (previous.isPresent()) return previous.get();

        quota.checkBulkAllowed(cmd.recruiterId());
        AttachedJob job = cmd.attachedJobId() == null ? null : jobs.verifyPublished(cmd.attachedJobId(), company);
        String owner = UUID.randomUUID().toString();
        if (!requests.claim(key, fingerprint, owner, clock.instant())) {
            return requests.replay(key, fingerprint, clock.instant()).orElseThrow(() ->
                    new ChatDomainException(ChatErrorCode.BULK_REQUEST_IN_PROGRESS, "Yêu cầu đang được xử lý"));
        }
        Result result = distribute(cmd, company, key, content, job);
        requests.complete(key, owner, result);
        return result;
    }

    private Result distribute(Command cmd, String company, String key, String content, AttachedJob job) {
        var lookups = cmd.applicationIds().stream().distinct()
                .map(id -> CompletableFuture.supplyAsync(() -> verify(cmd, company, id), workers)).toList();
        Map<String, List<ApplicationContext>> candidates = new LinkedHashMap<>();
        List<Delivery> results = new ArrayList<>();
        for (var lookup : lookups) {
            var row = lookup.join();
            if (row.failure() != null) results.add(row.failure());
            else candidates.computeIfAbsent(row.app().candidateId(), unused -> new ArrayList<>()).add(row.app());
        }

        // Process every verified candidate only once. A withdrawn application cannot hide a valid one.
        var sends = candidates.values().stream().map(group -> CompletableFuture.supplyAsync(
                () -> deliver(cmd.recruiterId(), key, group, content, job), workers)).toList();
        for (var send : sends) results.add(send.join());
        int success = (int) results.stream().filter(row -> row.status() == Status.SENT).count();
        int total = cmd.applicationIds().size();
        return new Result(cmd.clientRequestId(), total, candidates.size(), total - results.size(),
                success, results.size() - success, List.copyOf(results));
    }

    private record Lookup(ApplicationContext app, Delivery failure) {}

    private Lookup verify(Command cmd, String company, String id) {
        try {
            var app = verifier.verifyForRecruiter(id, cmd.bearerToken(), cmd.correlationId());
            if (!company.equals(app.companyId()) || !id.equals(app.applicationId())
                    || cmd.recruiterId().equals(app.candidateId())) throw forbidden();
            return new Lookup(app, null);
        } catch (ChatDomainException ex) {
            return new Lookup(null, Delivery.failed(id, null, ex.errorCode().code()));
        } catch (RuntimeException ex) {
            return new Lookup(null, Delivery.failed(id, null, "UPSTREAM_UNAVAILABLE"));
        }
    }

    private Delivery deliver(String sender, String key, List<ApplicationContext> group,
                             String content, AttachedJob job) {
        var eligible = group.stream().filter(app -> !app.isClosedForChat()).toList();
        var first = eligible.isEmpty() ? group.getFirst() : eligible.getFirst();
        String candidate = first.candidateId();
        if (eligible.isEmpty()) return Delivery.failed(first.applicationId(), candidate, "APPLICATION_CLOSED");
        try {
            String name = Objects.requireNonNullElse(first.snapshot().candidateName(), "bạn");
            String text = MessageContentSanitizer.sanitizeMessageContent(content.replace("{{candidateName}}", name));
            String clientId = "bulk:" + digest(key + ":" + candidate).substring(0, 48);
            var sent = chat.deliverBulk(sender, eligible, clientId, text, job, requests);
            return new Delivery(sent.context().applicationId(), candidate, sent.conversationId(),
                    sent.id(), Status.SENT, null);
        } catch (ChatDomainException ex) {
            return Delivery.failed(first.applicationId(), candidate, ex.errorCode().code());
        } catch (RuntimeException ex) {
            log.warn("event=bulk_chat_write_failed type={}", ex.getClass().getSimpleName());
            return Delivery.failed(first.applicationId(), candidate, "DELIVERY_FAILED");
        }
    }

    private static String digest(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ChatDomainException forbidden() {
        return new ChatDomainException(ChatErrorCode.CHAT_FORBIDDEN, "Không có quyền gửi tin cho đơn này");
    }

    @Override
    public void close() {
        workers.close();
    }
}
