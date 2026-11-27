package com.searchjob.application.adapter.out.client;

import com.searchjob.application.application.port.out.ProfileGateway;
import com.searchjob.application.application.model.Resume;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.util.*;

@Component
public class HttpProfileGateway implements ProfileGateway {
    private final ProfileCompanyClient client;
    private final ObjectMapper mapper;
    public HttpProfileGateway(ProfileCompanyClient client, ObjectMapper mapper) { this.client = client; this.mapper = mapper; }
    public Resume resume(UUID id, UUID user, String bearer) {
        var result = client.resume(id, user, bearer);
        return new Resume(result.id(), result.userId(), result.fileUrl(), result.storageProvider(), result.cloudinaryPublicId(),
                result.fileName(), result.contentType(), result.sizeBytes(), result.version());
    }
    public UUID ownCompany(String bearer) { return client.ownCompany(bearer); }
    public Map<String, Object> candidateSnapshot(UUID user, String bearer) {
        var profile = client.profile(user, bearer);
        var details = client.candidateDetails(user, bearer);
        var candidate = new LinkedHashMap<String,Object>();
        candidate.put("userId", user.toString()); candidate.put("fullName", profile.fullName()); candidate.put("email", profile.email());
        candidate.put("phone", profile.phone()); candidate.put("headline", profile.headline()); candidate.put("avatarUrl", profile.avatarUrl());
        candidate.put("skills", profile.skills() == null ? List.of() : profile.skills()); candidate.put("yearsOfExperience", profile.yearsOfExperience());
        // Capture plain JSON values to preserve JSONB round-trip equality and snapshot semantics.
        candidate.put("educations", mapper.convertValue(details.educations(), List.class));
        candidate.put("experiences", mapper.convertValue(details.experiences(), List.class));
        candidate.put("certificates", mapper.convertValue(details.certificates(), List.class));
        return candidate;
    }
}
