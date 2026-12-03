package com.searchjob.profile.adapter.out.persistence.mapper;

import com.searchjob.profile.adapter.out.persistence.document.CertificateDocument;
import com.searchjob.profile.adapter.out.persistence.document.EducationDocument;
import com.searchjob.profile.adapter.out.persistence.document.ExperienceDocument;
import com.searchjob.profile.adapter.out.persistence.document.ProfileDocument;
import com.searchjob.profile.adapter.out.persistence.document.ResumeDocument;
import com.searchjob.profile.domain.model.Certificate;
import com.searchjob.profile.domain.model.Education;
import com.searchjob.profile.domain.model.Experience;
import com.searchjob.profile.domain.model.Profile;
import com.searchjob.profile.domain.model.Resume;
import org.springframework.stereotype.Component;

import java.util.ArrayList;

/** Bidirectional mapper isolating pure domain aggregates from Spring Data MongoDB documents. */
@Component
public class ProfilePersistenceMapper {

    public Profile toDomain(ProfileDocument doc) {
        if (doc == null) {
            return null;
        }
        Profile profile = new Profile();
        profile.setId(doc.getId());
        profile.setUserId(doc.getUserId());
        profile.setFullName(doc.getFullName());
        profile.setEmail(doc.getEmail());
        profile.setPhone(doc.getPhone());
        profile.setHeadline(doc.getHeadline());
        profile.setSummary(doc.getSummary());
        profile.setLocation(doc.getLocation());
        profile.setAvatarUrl(doc.getAvatarUrl());
        profile.setAvatarPublicId(doc.getAvatarPublicId());
        profile.setAvatarCleared(doc.isAvatarCleared());
        profile.setDob(doc.getDob());
        profile.setGender(doc.getGender());
        profile.setAddress(doc.getAddress());
        profile.setDesiredJobTitle(doc.getDesiredJobTitle());
        profile.setMinDesiredSalary(doc.getMinDesiredSalary());
        profile.setMaxDesiredSalary(doc.getMaxDesiredSalary());
        profile.setCurrency(doc.getCurrency());
        profile.setDesiredLocation(doc.getDesiredLocation());
        profile.setDesiredLocations(doc.getDesiredLocations() != null ? new ArrayList<>(doc.getDesiredLocations()) : new ArrayList<>());
        profile.setYearsOfExperience(doc.getYearsOfExperience());
        profile.setExperienceLevel(doc.getExperienceLevel());
        profile.setDesiredIndustries(doc.getDesiredIndustries() != null ? new ArrayList<>(doc.getDesiredIndustries()) : new ArrayList<>());
        profile.setSalaryNegotiable(doc.isSalaryNegotiable());
        profile.setCurrentSeniorityLevels(doc.getCurrentSeniorityLevels() != null ? new ArrayList<>(doc.getCurrentSeniorityLevels()) : new ArrayList<>());
        profile.setEmploymentTypes(doc.getEmploymentTypes() != null ? new ArrayList<>(doc.getEmploymentTypes()) : new ArrayList<>());
        profile.setWorkMode(doc.getWorkMode());
        if (doc.getWorkPreferences() != null) {
            profile.setWorkPreferences(new Profile.WorkPreferences(
                    doc.getWorkPreferences().isHybrid(),
                    doc.getWorkPreferences().isThirteenthMonthSalary(),
                    doc.getWorkPreferences().isHealthInsurance()
            ));
        }
        profile.setJobSearchStatus(doc.getJobSearchStatus());
        if (doc.getPrivacy() != null) {
            profile.setPrivacy(new Profile.Privacy(
                    doc.getPrivacy().isSearchable(),
                    doc.getPrivacy().isShowEmail(),
                    doc.getPrivacy().isShowPhone()
            ));
        }
        profile.setSkills(doc.getSkills() != null ? new ArrayList<>(doc.getSkills()) : new ArrayList<>());
        profile.setCreatedAt(doc.getCreatedAt());
        profile.setUpdatedAt(doc.getUpdatedAt());
        return profile;
    }

    public ProfileDocument toDocument(Profile domain) {
        if (domain == null) {
            return null;
        }
        ProfileDocument doc = new ProfileDocument();
        doc.setId(domain.getId());
        doc.setUserId(domain.getUserId());
        doc.setFullName(domain.getFullName());
        doc.setEmail(domain.getEmail());
        doc.setPhone(domain.getPhone());
        doc.setHeadline(domain.getHeadline());
        doc.setSummary(domain.getSummary());
        doc.setLocation(domain.getLocation());
        doc.setAvatarUrl(domain.getAvatarUrl());
        doc.setAvatarPublicId(domain.getAvatarPublicId());
        doc.setAvatarCleared(domain.isAvatarCleared());
        doc.setDob(domain.getDob());
        doc.setGender(domain.getGender());
        doc.setAddress(domain.getAddress());
        doc.setDesiredJobTitle(domain.getDesiredJobTitle());
        doc.setMinDesiredSalary(domain.getMinDesiredSalary());
        doc.setMaxDesiredSalary(domain.getMaxDesiredSalary());
        doc.setCurrency(domain.getCurrency());
        doc.setDesiredLocation(domain.getDesiredLocation());
        doc.setDesiredLocations(new ArrayList<>(domain.getDesiredLocations()));
        doc.setYearsOfExperience(domain.getYearsOfExperience());
        doc.setExperienceLevel(domain.getExperienceLevel());
        doc.setDesiredIndustries(new ArrayList<>(domain.getDesiredIndustries()));
        doc.setSalaryNegotiable(domain.isSalaryNegotiable());
        doc.setCurrentSeniorityLevels(new ArrayList<>(domain.getCurrentSeniorityLevels()));
        doc.setEmploymentTypes(new ArrayList<>(domain.getEmploymentTypes()));
        doc.setWorkMode(domain.getWorkMode());

        ProfileDocument.WorkPreferencesDocument workPrefsDoc = new ProfileDocument.WorkPreferencesDocument();
        workPrefsDoc.setHybrid(domain.getWorkPreferences().isHybrid());
        workPrefsDoc.setThirteenthMonthSalary(domain.getWorkPreferences().isThirteenthMonthSalary());
        workPrefsDoc.setHealthInsurance(domain.getWorkPreferences().isHealthInsurance());
        doc.setWorkPreferences(workPrefsDoc);

        doc.setJobSearchStatus(domain.getJobSearchStatus());

        ProfileDocument.PrivacyDocument privacyDoc = new ProfileDocument.PrivacyDocument();
        privacyDoc.setSearchable(domain.getPrivacy().isSearchable());
        privacyDoc.setShowEmail(domain.getPrivacy().isShowEmail());
        privacyDoc.setShowPhone(domain.getPrivacy().isShowPhone());
        doc.setPrivacy(privacyDoc);

        doc.setSkills(new ArrayList<>(domain.getSkills()));
        doc.setCreatedAt(domain.getCreatedAt());
        doc.setUpdatedAt(domain.getUpdatedAt());
        return doc;
    }

    public Education toDomain(EducationDocument doc) {
        if (doc == null) {
            return null;
        }
        Education education = new Education();
        education.setId(doc.getId());
        education.setUserId(doc.getUserId());
        education.setSchool(doc.getSchool());
        education.setDegree(doc.getDegree());
        education.setFieldOfStudy(doc.getFieldOfStudy());
        education.setDescription(doc.getDescription());
        education.setStartDate(doc.getStartDate());
        education.setEndDate(doc.getEndDate());
        education.setStudying(doc.isStudying());
        return education;
    }

    public EducationDocument toDocument(Education domain) {
        if (domain == null) {
            return null;
        }
        EducationDocument doc = new EducationDocument();
        doc.setId(domain.getId());
        doc.setUserId(domain.getUserId());
        doc.setSchool(domain.getSchool());
        doc.setDegree(domain.getDegree());
        doc.setFieldOfStudy(domain.getFieldOfStudy());
        doc.setDescription(domain.getDescription());
        doc.setStartDate(domain.getStartDate());
        doc.setEndDate(domain.getEndDate());
        doc.setStudying(domain.isStudying());
        return doc;
    }

    public Experience toDomain(ExperienceDocument doc) {
        if (doc == null) {
            return null;
        }
        Experience experience = new Experience();
        experience.setId(doc.getId());
        experience.setUserId(doc.getUserId());
        experience.setCompany(doc.getCompany());
        experience.setTitle(doc.getTitle());
        experience.setLocation(doc.getLocation());
        experience.setDescription(doc.getDescription());
        experience.setStartDate(doc.getStartDate());
        experience.setEndDate(doc.getEndDate());
        experience.setCurrent(doc.isCurrent());
        return experience;
    }

    public ExperienceDocument toDocument(Experience domain) {
        if (domain == null) {
            return null;
        }
        ExperienceDocument doc = new ExperienceDocument();
        doc.setId(domain.getId());
        doc.setUserId(domain.getUserId());
        doc.setCompany(domain.getCompany());
        doc.setTitle(domain.getTitle());
        doc.setLocation(domain.getLocation());
        doc.setDescription(domain.getDescription());
        doc.setStartDate(domain.getStartDate());
        doc.setEndDate(domain.getEndDate());
        doc.setCurrent(domain.isCurrent());
        return doc;
    }

    public Certificate toDomain(CertificateDocument doc) {
        if (doc == null) {
            return null;
        }
        Certificate certificate = new Certificate();
        certificate.setId(doc.getId());
        certificate.setUserId(doc.getUserId());
        certificate.setName(doc.getName());
        certificate.setIssuer(doc.getIssuer());
        certificate.setCredentialId(doc.getCredentialId());
        certificate.setCredentialUrl(doc.getCredentialUrl());
        certificate.setAttachmentUrl(doc.getAttachmentUrl());
        certificate.setAttachmentPublicId(doc.getAttachmentPublicId());
        certificate.setAttachmentResourceType(doc.getAttachmentResourceType());
        certificate.setAttachmentFileName(doc.getAttachmentFileName());
        certificate.setAttachmentContentType(doc.getAttachmentContentType());
        certificate.setIssuedAt(doc.getIssuedAt());
        certificate.setExpiresAt(doc.getExpiresAt());
        return certificate;
    }

    public CertificateDocument toDocument(Certificate domain) {
        if (domain == null) {
            return null;
        }
        CertificateDocument doc = new CertificateDocument();
        doc.setId(domain.getId());
        doc.setUserId(domain.getUserId());
        doc.setName(domain.getName());
        doc.setIssuer(domain.getIssuer());
        doc.setCredentialId(domain.getCredentialId());
        doc.setCredentialUrl(domain.getCredentialUrl());
        doc.setAttachmentUrl(domain.getAttachmentUrl());
        doc.setAttachmentPublicId(domain.getAttachmentPublicId());
        doc.setAttachmentResourceType(domain.getAttachmentResourceType());
        doc.setAttachmentFileName(domain.getAttachmentFileName());
        doc.setAttachmentContentType(domain.getAttachmentContentType());
        doc.setIssuedAt(domain.getIssuedAt());
        doc.setExpiresAt(domain.getExpiresAt());
        return doc;
    }

    public Resume toDomain(ResumeDocument doc) {
        if (doc == null) {
            return null;
        }
        Resume resume = new Resume();
        resume.setId(doc.getId());
        resume.setUserId(doc.getUserId());
        resume.setCvId(doc.getCvId());
        resume.setFileUrl(doc.getFileUrl());
        resume.setStorageProvider(doc.getStorageProvider());
        resume.setCloudinaryPublicId(doc.getCloudinaryPublicId());
        resume.setFileName(doc.getFileName());
        resume.setCvTitle(doc.getCvTitle());
        resume.setContentType(doc.getContentType());
        resume.setSizeBytes(doc.getSizeBytes());
        resume.setVersion(doc.getVersion());
        resume.setDefault(doc.isDefault());
        resume.setParsingStatus(doc.getParsingStatus());
        resume.setParsedAt(doc.getParsedAt());
        resume.setCreatedAt(doc.getCreatedAt());
        return resume;
    }

    public ResumeDocument toDocument(Resume domain) {
        if (domain == null) {
            return null;
        }
        ResumeDocument doc = new ResumeDocument();
        doc.setId(domain.getId());
        doc.setUserId(domain.getUserId());
        doc.setCvId(domain.getCvId());
        doc.setFileUrl(domain.getFileUrl());
        doc.setStorageProvider(domain.getStorageProvider());
        doc.setCloudinaryPublicId(domain.getCloudinaryPublicId());
        doc.setFileName(domain.getFileName());
        doc.setCvTitle(domain.getCvTitle());
        doc.setContentType(domain.getContentType());
        doc.setSizeBytes(domain.getSizeBytes());
        doc.setVersion(domain.getVersion());
        doc.setDefault(domain.isDefault());
        doc.setParsingStatus(domain.getParsingStatus());
        doc.setParsedAt(domain.getParsedAt());
        doc.setCreatedAt(domain.getCreatedAt());
        return doc;
    }
}
