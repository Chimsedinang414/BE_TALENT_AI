package com.searchjob.profile.controller;

import com.searchjob.profile.dto.*;
import com.searchjob.profile.entity.Certificate;
import com.searchjob.profile.entity.Education;
import com.searchjob.profile.entity.Experience;
import com.searchjob.profile.service.ProfileService;
import com.searchjob.profile.security.ProfilePrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/candidate")
public class ProfileController {
    private final ProfileService service;
    public ProfileController(ProfileService service) { this.service = service; }

    @GetMapping("/profile")
    public Map<String, Object> getProfile(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(service.getOrCreate(principal.userId(), principal.claims()));
    }

    @PutMapping("/profile")
    public Map<String, Object> updateProfile(@AuthenticationPrincipal ProfilePrincipal principal,
                                             @Valid @RequestBody ProfileUpdateRequest request) {
        return data(service.updateProfile(principal.userId(), principal.claims(), request));
    }

    @GetMapping("/skills")
    public Map<String, Object> getSkills(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("skills", service.getSkills(principal.userId(), principal.claims())));
    }

    @PutMapping("/skills")
    public Map<String, Object> setSkills(@AuthenticationPrincipal ProfilePrincipal principal,
                                        @Valid @RequestBody SkillsRequest request) {
        return data(Map.of("skills", service.setSkills(principal.userId(), principal.claims(), request.skills()).skills));
    }

    @GetMapping("/education")
    public Map<String, Object> getEducation(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getEducation(principal.userId())));
    }

    @PostMapping("/education")
    public ResponseEntity<Map<String, Object>> addEducation(@AuthenticationPrincipal ProfilePrincipal principal,
                                                              @Valid @RequestBody EducationRequest request) {
        Education education = service.addEducation(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(education));
    }

    @PutMapping("/education/{id}")
    public Map<String, Object> updateEducation(@AuthenticationPrincipal ProfilePrincipal principal, @PathVariable String id,
                                                @Valid @RequestBody EducationRequest request) {
        return data(service.updateEducation(principal.userId(), id, request));
    }

    @DeleteMapping("/education/{id}")
    public ResponseEntity<Void> deleteEducation(@AuthenticationPrincipal ProfilePrincipal principal, @PathVariable String id) {
        service.deleteEducation(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/experience")
    public Map<String, Object> getExperience(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getExperience(principal.userId())));
    }

    @PostMapping("/experience")
    public ResponseEntity<Map<String, Object>> addExperience(@AuthenticationPrincipal ProfilePrincipal principal,
                                                               @Valid @RequestBody ExperienceRequest request) {
        Experience experience = service.addExperience(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(experience));
    }

    @PutMapping("/experience/{id}")
    public Map<String,Object> updateExperience(@AuthenticationPrincipal ProfilePrincipal principal, @PathVariable String id,
                                               @Valid @RequestBody ExperienceRequest request) {
        return data(service.updateExperience(principal.userId(), id, request));
    }

    @DeleteMapping("/experience/{id}")
    public ResponseEntity<Void> deleteExperience(@AuthenticationPrincipal ProfilePrincipal principal, @PathVariable String id) {
        service.deleteExperience(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/certificates")
    public Map<String,Object> getCertificates(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.getCertificates(principal.userId())));
    }

    @PostMapping("/certificates")
    public ResponseEntity<Map<String,Object>> addCertificate(@AuthenticationPrincipal ProfilePrincipal principal,
                                                               @Valid @RequestBody CertificateRequest request) {
        Certificate certificate = service.addCertificate(principal.userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(data(certificate));
    }

    @DeleteMapping("/certificates/{id}")
    public ResponseEntity<Void> deleteCertificate(@AuthenticationPrincipal ProfilePrincipal principal, @PathVariable String id) {
        service.deleteCertificate(principal.userId(), id);
        return ResponseEntity.noContent().build();
    }

    private Map<String,Object> data(Object value) { return Map.of("success", true, "data", value); }

    public record SkillsRequest(@NotEmpty List<@NotBlank @Size(max=100) String> skills) {}
}
