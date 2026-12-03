package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.*;
import com.searchjob.profile.domain.exception.*;
import com.searchjob.profile.domain.model.CandidateIdentity;
import com.searchjob.profile.domain.model.Resume;

/** Collects submission inputs without changing the selected resume or storing an application. */
public class ApplicationProfileService implements ApplicationProfileUseCase {
    private final ProfileUseCases profiles;
    private final ResumeUseCases resumes;
    private final EducationUseCases educations;
    private final ExperienceUseCases experiences;
    private final CertificateUseCases certificates;

    public ApplicationProfileService(ProfileUseCases profiles, ResumeUseCases resumes, EducationUseCases educations,
                                     ExperienceUseCases experiences, CertificateUseCases certificates) {
        this.profiles = profiles;
        this.resumes = resumes;
        this.educations = educations;
        this.experiences = experiences;
        this.certificates = certificates;
    }

    @Override public Snapshot snapshot(CandidateIdentity candidate, String resumeId) {
        Resume resume;
        try { resume = resumes.getCandidateResume(candidate.userId(), resumeId); }
        catch (ResourceNotFoundException ex) { throw new ResumeNotFoundException(); }
        // Preserve REST's lazy initialization and avatar fallback using verified JWT claims.
        var profile = profiles.getOrCreateProfile(candidate);
        if (profile.getFullName() == null || profile.getFullName().isBlank()
                || profile.getEmail() == null || profile.getEmail().isBlank()) throw new IncompleteProfileException();
        return new Snapshot(profile, resume, educations.getEducation(candidate.userId()),
                experiences.getExperience(candidate.userId()), certificates.getCertificates(candidate.userId()));
    }
}
