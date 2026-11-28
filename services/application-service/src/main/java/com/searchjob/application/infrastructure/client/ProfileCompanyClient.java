package com.searchjob.application.infrastructure.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.searchjob.application.domain.ApplicationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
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
            String phone, String headline, String avatarUrl, List<String> skills, Integer yearsOfExperience) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record ProfileEnvelope(Profile data) {}
    public interface OwnedDetail { UUID userId(); }
    @JsonIgnoreProperties(ignoreUnknown = true) public record Education(String id, UUID userId,
            String school, String degree, String fieldOfStudy, String description,
            String startDate, String endDate, boolean isStudying) implements OwnedDetail {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record Experience(String id, UUID userId,
            String company, String title, String location, String description,
            String startDate, String endDate, boolean current) implements OwnedDetail {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record Certificate(String id, UUID userId,
            String name, String issuer, String credentialId, String credentialUrl,
            String attachmentUrl, String attachmentFileName, String attachmentContentType,
            String issuedAt, String expiresAt) implements OwnedDetail {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record DetailItems<T>(List<T> items) {}
    @JsonIgnoreProperties(ignoreUnknown = true) public record DetailsEnvelope<T>(DetailItems<T> data) {}
    public record CandidateDetails(List<Education> educations, List<Experience> experiences,
            List<Certificate> certificates) {}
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
                throw new ApplicationException(ApplicationException.Kind.INVALID_INPUT, "PROFILE_INCOMPLETE", "Complete your name and email before applying");
            return body.data();
        } catch (RestClientResponseException e) { throw remote(e, "PROFILE_NOT_FOUND", "Candidate profile not found"); }
        catch (RestClientException e) { throw ApplicationException.unavailable("Profile Service"); }
    }
    public CandidateDetails candidateDetails(UUID user, String bearer) {
        return new CandidateDetails(
                details("education", user, bearer, new ParameterizedTypeReference<DetailsEnvelope<Education>>() {}),
                details("experience", user, bearer, new ParameterizedTypeReference<DetailsEnvelope<Experience>>() {}),
                details("certificates", user, bearer, new ParameterizedTypeReference<DetailsEnvelope<Certificate>>() {}));
    }
    private <T extends OwnedDetail> List<T> details(String section, UUID user, String bearer,
            ParameterizedTypeReference<DetailsEnvelope<T>> type) {
        try {
            var body = profiles.get().uri("/api/v1/candidate/{section}", section)
                    .header("Authorization", bearer).retrieve().body(type);
            if (body == null || body.data() == null || body.data().items() == null
                    || body.data().items().stream().anyMatch(item -> item == null || !user.equals(item.userId())))
                throw ApplicationException.unavailable("Profile Service");
            return List.copyOf(body.data().items());
        } catch (RestClientResponseException e) { throw remote(e, "PROFILE_NOT_FOUND", "Candidate profile details not found"); }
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
            case 404 -> new ApplicationException(ApplicationException.Kind.NOT_FOUND, missing, message);
            case 401 -> new ApplicationException(ApplicationException.Kind.UNAUTHENTICATED, "INVALID_TOKEN", "Dependency rejected access token");
            case 403 -> new ApplicationException(ApplicationException.Kind.FORBIDDEN, "FORBIDDEN", "Dependency denied access");
            default -> ApplicationException.unavailable("Profile/Company Service");
        };
    }
}
