package com.searchjob.profile.service;

import com.searchjob.profile.dto.*;
import com.searchjob.profile.entity.Certificate;
import com.searchjob.profile.entity.Education;
import com.searchjob.profile.entity.Experience;
import com.searchjob.profile.entity.Profile;
import com.searchjob.profile.repository.CertificateRepository;
import com.searchjob.profile.repository.EducationRepository;
import com.searchjob.profile.repository.ExperienceRepository;
import com.searchjob.profile.repository.ProfileRepository;
import io.jsonwebtoken.Claims;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ProfileService {
    private final ProfileRepository repository;
    private final EducationRepository educationRepository;
    private final ExperienceRepository experienceRepository;
    private final CertificateRepository certificateRepository;
    public ProfileService(ProfileRepository repository, EducationRepository educationRepository,
                          ExperienceRepository experienceRepository, CertificateRepository certificateRepository) {
        this.repository = repository; this.educationRepository = educationRepository;
        this.experienceRepository = experienceRepository; this.certificateRepository = certificateRepository;
    }

    public Profile getOrCreate(String userId, Claims claims) {
        return repository.findByUserId(userId).orElseGet(() -> {
            Profile profile = new Profile();
            profile.userId = userId;
            profile.email = claims.get("email", String.class);
            profile.fullName = claims.get("displayName", String.class);
            profile.createdAt = Instant.now();
            profile.updatedAt = profile.createdAt;
            return repository.save(profile);
        });
    }

    public Profile updateProfile(String userId, Claims claims, ProfileUpdateRequest request) {
        Profile p = getOrCreate(userId, claims);
        if (request.fullName() != null) p.fullName = request.fullName();
        if (request.email() != null) p.email = request.email();
        if (request.phone() != null) p.phone = request.phone();
        if (request.headline() != null) p.headline = request.headline();
        if (request.summary() != null) p.summary = request.summary();
        if (request.location() != null) p.location = request.location();
        if (request.avatarUrl() != null) p.avatarUrl = request.avatarUrl();
        if (request.dob() != null) p.dob = request.dob();
        if (request.gender() != null) p.gender = request.gender();
        if (request.address() != null) p.address = request.address();
        if (request.desiredJobTitle() != null) p.desiredJobTitle = request.desiredJobTitle();
        if (request.minDesiredSalary() != null) p.minDesiredSalary = request.minDesiredSalary();
        if (request.maxDesiredSalary() != null) p.maxDesiredSalary = request.maxDesiredSalary();
        if (request.currency() != null) p.currency = request.currency();
        if (request.desiredLocation() != null) p.desiredLocation = request.desiredLocation();
        if (request.yearsOfExperience() != null) p.yearsOfExperience = request.yearsOfExperience();
        if (request.jobSearchStatus() != null) p.jobSearchStatus = request.jobSearchStatus();
        if (request.searchable() != null) p.privacy.isSearchable = request.searchable();
        if (request.showEmail() != null) p.privacy.showEmail = request.showEmail();
        if (request.showPhone() != null) p.privacy.showPhone = request.showPhone();
        return save(p);
    }

    public List<String> getSkills(String userId, Claims claims) { return getOrCreate(userId, claims).skills; }
    public Profile setSkills(String userId, Claims claims, List<String> skills) {
        Profile p = getOrCreate(userId, claims);
        p.skills = skills.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).distinct().toList();
        return save(p);
    }

    public List<Education> getEducation(String userId) { return educationRepository.findAllByUserIdOrderByStartDateDesc(userId); }
    public Education addEducation(String userId, EducationRequest r) {
        Education e = new Education();
        e.id = UUID.randomUUID().toString();
        e.userId = userId;
        e.school = r.school();
        e.degree = r.degree();
        e.fieldOfStudy = r.fieldOfStudy();
        e.description = r.description();
        e.startDate = r.startDate();
        e.endDate = r.endDate();
        e.isStudying = r.isStudying();
        return educationRepository.save(e);
    }
    public Education updateEducation(String userId, String id, EducationRequest r) {
        Education e = educationRepository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("Education not found"));
        e.school = r.school();
        e.degree = r.degree();
        e.fieldOfStudy = r.fieldOfStudy();
        e.description = r.description();
        e.startDate = r.startDate();
        e.endDate = r.endDate();
        e.isStudying = r.isStudying();
        return educationRepository.save(e);
    }
    public void deleteEducation(String userId,String id) { educationRepository.delete(educationRepository.findByUserIdAndId(userId,id).orElseThrow(()->notFound("Education not found"))); }

    public List<Experience> getExperience(String userId) { return experienceRepository.findAllByUserIdOrderByStartDateDesc(userId); }
    public Experience addExperience(String userId,ExperienceRequest r) {
        Experience e=new Experience(); e.id=UUID.randomUUID().toString(); e.userId=userId; e.company=r.company(); e.title=r.title();
        e.location=r.location(); e.description=r.description(); e.startDate=r.startDate(); e.endDate=r.endDate(); e.current=r.current(); return experienceRepository.save(e);
    }
    public Experience updateExperience(String userId,String id,ExperienceRequest r) {
        Experience e=experienceRepository.findByUserIdAndId(userId,id).orElseThrow(()->notFound("Experience not found"));
        e.company=r.company(); e.title=r.title(); e.location=r.location(); e.description=r.description(); e.startDate=r.startDate(); e.endDate=r.endDate(); e.current=r.current(); return experienceRepository.save(e);
    }
    public void deleteExperience(String userId,String id) { experienceRepository.delete(experienceRepository.findByUserIdAndId(userId,id).orElseThrow(()->notFound("Experience not found"))); }

    public List<Certificate> getCertificates(String userId) { return certificateRepository.findAllByUserIdOrderByIssuedAtDesc(userId); }
    public Certificate addCertificate(String userId,CertificateRequest r) {
        Certificate c=new Certificate(); c.id=UUID.randomUUID().toString(); c.userId=userId; c.name=r.name(); c.issuer=r.issuer();
        c.credentialId=r.credentialId(); c.credentialUrl=r.credentialUrl(); c.issuedAt=r.issuedAt(); c.expiresAt=r.expiresAt(); return certificateRepository.save(c);
    }
    public void deleteCertificate(String userId,String id) { certificateRepository.delete(certificateRepository.findByUserIdAndId(userId,id).orElseThrow(()->notFound("Certificate not found"))); }

    private Profile save(Profile p) { p.updatedAt=Instant.now(); return repository.save(p); }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND,message); }
}
