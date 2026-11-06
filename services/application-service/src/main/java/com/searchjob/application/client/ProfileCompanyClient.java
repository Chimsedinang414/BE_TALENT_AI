package com.searchjob.application.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.searchjob.application.exception.ApplicationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;

@Component
public class ProfileCompanyClient {
    @JsonIgnoreProperties(ignoreUnknown = true) public record Resume(UUID id, UUID userId, String fileUrl,
            String storageProvider, String cloudinaryPublicId, String fileName, String contentType, long sizeBytes, int version) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ResumeEnvelope(Resume data) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record Profile(UUID userId, String fullName, String email,
            String phone, String headline, List<String> skills, Integer yearsOfExperience) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ProfileEnvelope(Profile data) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record Company(UUID id) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record CompanyEnvelope(Company data) {}
    private final RestClient profiles;
    private final RestClient companies;
    public ProfileCompanyClient(@Value("${clients.profile-url}") String profileUrl, @Value("${clients.company-url}") String companyUrl) {
        profiles = client(profileUrl); companies = client(companyUrl);
    }
    private static RestClient client(String url) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }
    public Resume resume(UUID id, UUID user, String bearer) {
        try {
            var body = profiles.get().uri("/api/v1/cvs/{id}", id).header("Authorization", bearer).retrieve().body(ResumeEnvelope.class);
            if (body == null || body.data() == null || !id.equals(body.data().id()) || !user.equals(body.data().userId()))
                throw ApplicationException.unavailable("Profile Service");
            return body.data();
        } catch (RestClientResponseException e) { throw remote(e, "CV_NOT_FOUND", "CV not found or not owned by you"); }
        catch (RestClientException e) { throw ApplicationException.unavailable("Profile Service"); }
    }
    public Profile profile(UUID user, String bearer) {
        try {
            var body = profiles.get().uri("/api/v1/candidate/profile").header("Authorization", bearer).retrieve().body(ProfileEnvelope.class);
            if (body == null || body.data() == null || !user.equals(body.data().userId())
                    || body.data().fullName() == null || body.data().fullName().isBlank()
                    || body.data().email() == null || body.data().email().isBlank())
                throw new ApplicationException(400, "PROFILE_INCOMPLETE", "Complete your name and email before applying");
            return body.data();
        } catch (RestClientResponseException e) { throw remote(e, "PROFILE_NOT_FOUND", "Candidate profile not found"); }
        catch (RestClientException e) { throw ApplicationException.unavailable("Profile Service"); }
    }
    public UUID ownCompany(String bearer) {
        try {
            var body = companies.get().uri("/api/v1/recruiter/company").header("Authorization", bearer).retrieve().body(CompanyEnvelope.class);
            if (body == null || body.data() == null || body.data().id() == null) throw ApplicationException.unavailable("Company Service");
            return body.data().id();
        } catch (RestClientResponseException e) { throw remote(e, "COMPANY_NOT_FOUND", "Recruiter has no company"); }
        catch (RestClientException e) { throw ApplicationException.unavailable("Company Service"); }
    }
    private static ApplicationException remote(RestClientResponseException e, String missing, String message) {
        return switch (e.getStatusCode().value()) {
            case 404 -> new ApplicationException(404, missing, message);
            case 401 -> new ApplicationException(401, "INVALID_TOKEN", "Dependency rejected access token");
            case 403 -> new ApplicationException(403, "FORBIDDEN", "Dependency denied access");
            default -> ApplicationException.unavailable("Profile/Company Service");
        };
    }
}
