package com.searchjob.application.controller;

import com.searchjob.application.dto.Requests.*;
import com.searchjob.application.dto.Responses.*;
import com.searchjob.application.entity.ApplicationStatus;
import com.searchjob.application.service.ApplicationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class ApplicationController {
    private final ApplicationService service;
    public ApplicationController(ApplicationService service) { this.service=service; }
    private static final String READ = "(hasRole('CANDIDATE') or hasRole('RECRUITER')) and (hasAuthority('application:read') or hasAuthority('application:*'))";
    @PostMapping("/applications")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:create') or hasAuthority('application:*'))")
    public ResponseEntity<Envelope<ApplicationView>> submit(@AuthenticationPrincipal UUID user,
            @RequestHeader("Authorization") String bearer, @Valid @RequestBody Submit request,
            @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        var result = service.submit(user, bearer, request, correlation(correlation));
        return ResponseEntity.created(URI.create("/api/v1/applications/" + result.id())).body(Envelope.of(result));
    }
    @GetMapping("/applications")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:read') or hasAuthority('application:*'))")
    public Envelope<PageData<ApplicationView>> list(@AuthenticationPrincipal UUID user,
            @RequestParam(required=false) ApplicationStatus status,
            @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Envelope.of(service.candidateList(user, status, page, size));
    }
    @GetMapping("/applications/{id}") @PreAuthorize(READ)
    public Envelope<ApplicationView> detail(@PathVariable UUID id, Authentication auth, @RequestHeader("Authorization") String bearer) {
        return Envelope.of(service.detail(id, auth, bearer));
    }
    @GetMapping("/applications/{id}/history") @PreAuthorize(READ)
    public Envelope<List<History>> history(@PathVariable UUID id, Authentication auth, @RequestHeader("Authorization") String bearer) {
        return Envelope.of(service.history(id, auth, bearer));
    }
    @GetMapping("/applications/{id}/resume") @PreAuthorize(READ)
    public Envelope<Download> download(@PathVariable UUID id, Authentication auth, @RequestHeader("Authorization") String bearer) {
        return Envelope.of(service.download(id, auth, bearer));
    }
    @PostMapping("/applications/{id}/withdraw")
    @PreAuthorize("hasRole('CANDIDATE') and (hasAuthority('application:delete') or hasAuthority('application:*'))")
    public Envelope<ApplicationView> withdraw(@PathVariable UUID id, @AuthenticationPrincipal UUID user,
            @Valid @RequestBody Withdraw request, @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return Envelope.of(service.withdraw(id, user, request, correlation(correlation)));
    }
    @GetMapping("/recruiter/jobs/{id}/applications")
    @PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:read') or hasAuthority('application:*'))")
    public Envelope<PageData<ApplicationView>> recruiterList(@PathVariable UUID id, @RequestHeader("Authorization") String bearer,
            @RequestParam(required=false) ApplicationStatus status,
            @RequestParam(defaultValue="0") @Min(0) @Max(10000) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Envelope.of(service.recruiterList(id, bearer, status, page, size));
    }
    @PatchMapping("/applications/{id}/status")
    @PreAuthorize("hasRole('RECRUITER') and (hasAuthority('application:update') or hasAuthority('application:*'))")
    public Envelope<ApplicationView> update(@PathVariable UUID id, @AuthenticationPrincipal UUID user,
            @RequestHeader("Authorization") String bearer, @Valid @RequestBody UpdateStatus request,
            @RequestHeader(value="X-Correlation-ID", required=false) UUID correlation) {
        return Envelope.of(service.update(id, user, bearer, request, correlation(correlation)));
    }
    private static UUID correlation(UUID value) { return value == null ? UUID.randomUUID() : value; }
}
