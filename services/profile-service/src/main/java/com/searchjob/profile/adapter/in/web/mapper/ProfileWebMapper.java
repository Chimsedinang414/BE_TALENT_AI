package com.searchjob.profile.adapter.in.web.mapper;

import com.searchjob.profile.adapter.in.web.dto.request.CertificateRequest;
import com.searchjob.profile.adapter.in.web.dto.request.EducationRequest;
import com.searchjob.profile.adapter.in.web.dto.request.ExperienceRequest;
import com.searchjob.profile.adapter.in.web.dto.request.ProfileUpdateRequest;
import com.searchjob.profile.adapter.in.web.dto.request.UpdateCvRequest;
import com.searchjob.profile.adapter.in.web.dto.response.CertificateResponse;
import com.searchjob.profile.adapter.in.web.dto.response.EducationResponse;
import com.searchjob.profile.adapter.in.web.dto.response.ExperienceResponse;
import com.searchjob.profile.adapter.in.web.dto.response.ProfileResponse;
import com.searchjob.profile.adapter.in.web.dto.response.ResumeResponse;
import com.searchjob.profile.application.port.in.AddCertificateCommand;
import com.searchjob.profile.application.port.in.SaveEducationCommand;
import com.searchjob.profile.application.port.in.SaveExperienceCommand;
import com.searchjob.profile.application.port.in.UpdateProfileCommand;
import com.searchjob.profile.application.port.in.UpdateResumeMetadataCommand;
import com.searchjob.profile.domain.exception.InvalidProfileInputException;
import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.Education;
import com.searchjob.profile.domain.model.Experience;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.Profile;
import com.searchjob.profile.domain.model.Resume;
import com.searchjob.profile.security.ProfilePrincipal;
import io.jsonwebtoken.Claims;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** Translates Spring Web inputs and domain aggregates at the HTTP boundary. */
@Component
public class ProfileWebMapper {

    private static final long MAX_BUFFERED_UPLOAD_BYTES = 10L * 1024 * 1024;

    public CandidateIdentity toCandidateIdentity(ProfilePrincipal principal) {
        if (principal == null) {
            return new CandidateIdentity(null, null, null);
        }
        Claims claims = principal.claims();
        String email = claims != null ? claims.get("email", String.class) : null;
        String displayName = claims != null ? claims.get("displayName", String.class) : null;
        String avatarUrl = claims != null ? claims.get("avatarUrl", String.class) : null;
        return new CandidateIdentity(principal.userId(), email, displayName, avatarUrl, principal.bearerToken());
    }

    public FilePayload toFilePayload(MultipartFile file) {
        if (file == null) {
            return null;
        }
        if (file.isEmpty()) {
            return new FilePayload(file.getOriginalFilename(), file.getContentType(), 0L, new byte[0]);
        }
        long size = file.getSize();
        if (size > MAX_BUFFERED_UPLOAD_BYTES) {
            return new FilePayload(file.getOriginalFilename(), file.getContentType(), size, new byte[0]);
        }
        try {
            return new FilePayload(file.getOriginalFilename(), file.getContentType(), size, file.getBytes());
        } catch (IOException ex) {
            throw new InvalidProfileInputException("Unable to read uploaded file", ex);
        }
    }

    public UpdateProfileCommand toCommand(ProfileUpdateRequest request) {
        UpdateProfileCommand.WorkPreferencesInput prefs = request.workPreferences() != null
                ? new UpdateProfileCommand.WorkPreferencesInput(
                        request.workPreferences().hybrid(),
                        request.workPreferences().thirteenthMonthSalary(),
                        request.workPreferences().healthInsurance())
                : null;
        return new UpdateProfileCommand(
                request.fullName(),
                request.email(),
                request.phone(),
                request.headline(),
                request.summary(),
                request.location(),
                request.avatarUrl(),
                request.dob(),
                request.gender(),
                request.address(),
                request.desiredJobTitle(),
                request.minDesiredSalary(),
                request.maxDesiredSalary(),
                request.currency(),
                request.desiredLocation(),
                request.yearsOfExperience(),
                request.jobSearchStatus(),
                request.searchable(),
                request.showEmail(),
                request.showPhone(),
                request.desiredIndustries(),
                request.experienceLevel(),
                request.salaryNegotiable(),
                request.desiredLocations(),
                request.currentSeniorityLevels(),
                request.employmentTypes(),
                request.workMode(),
                prefs
        );
    }

    public SaveEducationCommand toCommand(EducationRequest request) {
        return new SaveEducationCommand(
                request.school(),
                request.degree(),
                request.fieldOfStudy(),
                request.description(),
                request.startDate(),
                request.endDate(),
                request.isStudying()
        );
    }

    public SaveExperienceCommand toCommand(ExperienceRequest request) {
        return new SaveExperienceCommand(
                request.company(),
                request.title(),
                request.location(),
                request.description(),
                request.startDate(),
                request.endDate(),
                request.current()
        );
    }

    public AddCertificateCommand toCommand(CertificateRequest request) {
        return new AddCertificateCommand(
                request.name(),
                request.issuer(),
                request.credentialId(),
                request.credentialUrl(),
                request.issuedAt(),
                request.expiresAt()
        );
    }

    public UpdateResumeMetadataCommand toCommand(UpdateCvRequest request) {
        return new UpdateResumeMetadataCommand(request.title(), request.isDefault());
    }

    public ProfileResponse toResponse(Profile profile) {
        return ProfileResponse.from(profile);
    }

    public EducationResponse toResponse(Education education) {
        return EducationResponse.from(education);
    }

    public List<EducationResponse> toEducationResponses(List<Education> educations) {
        return educations.stream().map(EducationResponse::from).toList();
    }

    public ExperienceResponse toResponse(Experience experience) {
        return ExperienceResponse.from(experience);
    }

    public List<ExperienceResponse> toExperienceResponses(List<Experience> experiences) {
        return experiences.stream().map(ExperienceResponse::from).toList();
    }

    public CertificateResponse toResponse(Certificate certificate) {
        return CertificateResponse.from(certificate);
    }

    public List<CertificateResponse> toCertificateResponses(List<Certificate> certificates) {
        return certificates.stream().map(CertificateResponse::from).toList();
    }

    public ResumeResponse toResponse(Resume resume) {
        return ResumeResponse.from(resume);
    }

    public List<ResumeResponse> toResumeResponses(List<Resume> resumes) {
        return resumes.stream().map(ResumeResponse::from).toList();
    }

    public Map<String, Object> envelope(Object value) {
        return Map.of("success", true, "data", value);
    }
}
