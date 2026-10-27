package com.searchjob.profile.controller;

import com.searchjob.profile.security.ProfilePrincipal;
import com.searchjob.profile.service.ResumeService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/cvs")
public class ResumeController {
    private final ResumeService service;
    public ResumeController(ResumeService service) { this.service = service; }

    @GetMapping
    public Map<String,Object> list(@AuthenticationPrincipal ProfilePrincipal principal) {
        return data(Map.of("items", service.list(principal.userId())));
    }

    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String,Object>> upload(@AuthenticationPrincipal ProfilePrincipal principal,
                                                       @RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(data(service.upload(principal.userId(),file,null)));
    }

    @GetMapping("/{id}")
    public Map<String,Object> get(@AuthenticationPrincipal ProfilePrincipal principal,@PathVariable String id) {
        return data(service.get(principal.userId(),id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal ProfilePrincipal principal,@PathVariable String id) {
        service.delete(principal.userId(),id); return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/versions")
    public Map<String,Object> versions(@AuthenticationPrincipal ProfilePrincipal principal,@PathVariable String id) {
        return data(Map.of("items",service.versions(principal.userId(),id)));
    }

    @PostMapping(path="/{id}/versions", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String,Object>> addVersion(@AuthenticationPrincipal ProfilePrincipal principal,
            @PathVariable String id,@RequestPart("file") MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(data(service.upload(principal.userId(),file,id)));
    }

    @PatchMapping("/{id}/default")
    public ResponseEntity<Void> setDefault(@AuthenticationPrincipal ProfilePrincipal principal,@PathVariable String id) {
        service.setDefault(principal.userId(),id); return ResponseEntity.noContent().build();
    }

    private Map<String,Object> data(Object value) { return Map.of("success",true,"data",value); }
}
