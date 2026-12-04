package com.searchjob.jobpostingservice.presentation.rest.controller;

import com.searchjob.jobpostingservice.application.port.CompanyPort;
import com.searchjob.jobpostingservice.application.result.HotPostOperation;
import com.searchjob.jobpostingservice.application.usecase.HotPostUseCase;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/recruiter/jobs/{jobId}/hot")
public class HotPostController {
  private final CompanyPort companies;
  private final HotPostUseCase hotPosts;

  public HotPostController(CompanyPort companies, HotPostUseCase hotPosts) {
    this.companies = companies;
    this.hotPosts = hotPosts;
  }

  @PostMapping
  @Operation(summary = "Request hot status using the company's current subscription allowance")
  public ResponseEntity<HotPostOperation> request(
      @AuthenticationPrincipal UUID userId,
      @PathVariable UUID jobId,
      @RequestHeader("Authorization") String authorization,
      @RequestHeader("Idempotency-Key") UUID key) {
    var company = companies.getOwn(authorization);
    return ResponseEntity.accepted().body(hotPosts.request(userId, company, jobId, key));
  }

  @GetMapping
  @Operation(summary = "Poll the latest hot-post request result")
  public HotPostOperation status(
      @PathVariable UUID jobId, @RequestHeader("Authorization") String authorization) {
    return hotPosts.status(companies.getOwn(authorization), jobId);
  }
}
