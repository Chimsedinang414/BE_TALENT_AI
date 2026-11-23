package com.searchjob.profile.service;

import com.searchjob.profile.cloudinary.CloudinaryService;
import com.searchjob.profile.cloudinary.CloudinaryUploadResult;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ProfileService {
    private static final Logger log = LoggerFactory.getLogger(ProfileService.class);

    private final ProfileRepository repository;
    private final EducationRepository educationRepository;
    private final ExperienceRepository experienceRepository;
    private final CertificateRepository certificateRepository;
    private final CloudinaryService cloudinaryService;

    @Autowired
    public ProfileService(ProfileRepository repository, EducationRepository educationRepository,
                          ExperienceRepository experienceRepository, CertificateRepository certificateRepository,
                          CloudinaryService cloudinaryService) {
        this.repository = repository;
        this.educationRepository = educationRepository;
        this.experienceRepository = experienceRepository;
        this.certificateRepository = certificateRepository;
        this.cloudinaryService = cloudinaryService;
    }

    public ProfileService(ProfileRepository repository, EducationRepository educationRepository,
                          ExperienceRepository experienceRepository, CertificateRepository certificateRepository) {
        this(repository, educationRepository, experienceRepository, certificateRepository, null);
    }

    public Profile getOrCreate(String userId, Claims claims) {
        return repository.findByUserId(userId).orElseGet(() -> {
            Profile profile = new Profile();
            profile.userId = userId;
            profile.email = claims != null ? claims.get("email", String.class) : null;
            profile.fullName = claims != null ? claims.get("displayName", String.class) : null;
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
        if (request.yearsOfExperience() != null) p.yearsOfExperience = request.yearsOfExperience();
        if (request.jobSearchStatus() != null) p.jobSearchStatus = request.jobSearchStatus();
        if (request.desiredIndustries() != null) p.desiredIndustries = normalizeList(request.desiredIndustries());
        if (request.experienceLevel() != null) {
            String level = request.experienceLevel().strip();
            p.experienceLevel = level.isEmpty() ? null : level;
        }
        if (request.salaryNegotiable() != null) p.salaryNegotiable = request.salaryNegotiable();
        if (request.desiredLocations() != null) {
            p.desiredLocations = normalizeList(request.desiredLocations());
            p.desiredLocation = p.desiredLocations.isEmpty() ? null : p.desiredLocations.get(0);
        } else if (request.desiredLocation() != null) {
            p.desiredLocations = normalizeList(List.of(request.desiredLocation()));
            p.desiredLocation = p.desiredLocations.isEmpty() ? null : p.desiredLocations.get(0);
        }
        if (request.currentSeniorityLevels() != null) {
            p.currentSeniorityLevels = normalizeList(request.currentSeniorityLevels());
        }
        if (request.employmentTypes() != null) p.employmentTypes = normalizeList(request.employmentTypes());
        if (request.workMode() != null) {
            String mode = request.workMode().strip();
            p.workMode = mode.isEmpty() ? null : mode;
        }
        if (request.workPreferences() != null) {
            if (p.workPreferences == null) p.workPreferences = new Profile.WorkPreferences();
            if (request.workPreferences().hybrid() != null) p.workPreferences.hybrid = request.workPreferences().hybrid();
            if (request.workPreferences().thirteenthMonthSalary() != null) {
                p.workPreferences.thirteenthMonthSalary = request.workPreferences().thirteenthMonthSalary();
            }
            if (request.workPreferences().healthInsurance() != null) {
                p.workPreferences.healthInsurance = request.workPreferences().healthInsurance();
            }
        }
        if (p.privacy == null) p.privacy = new Profile.Privacy();
        if (request.searchable() != null) p.privacy.isSearchable = request.searchable();
        if (request.showEmail() != null) p.privacy.showEmail = request.showEmail();
        if (request.showPhone() != null) p.privacy.showPhone = request.showPhone();
        return save(p);
    }

    public Profile uploadAvatar(String userId, Claims claims, MultipartFile file) {
        if (cloudinaryService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cloudinary service is not configured");
        }
        Profile p = getOrCreate(userId, claims);

        String previousPublicId = p.avatarPublicId;
        CloudinaryUploadResult uploadResult = cloudinaryService.uploadImage(file, "avatars/" + userId);
        p.avatarUrl = uploadResult.secureUrl();
        p.avatarPublicId = uploadResult.publicId();
        Profile saved = save(p);
        deleteCloudinaryAsset(previousPublicId, "image", "previous avatar");
        return saved;
    }

    public Profile deleteAvatar(String userId, Claims claims) {
        Profile p = getOrCreate(userId, claims);
        String previousPublicId = p.avatarPublicId;
        p.avatarUrl = null;
        p.avatarPublicId = null;
        Profile saved = save(p);
        deleteCloudinaryAsset(previousPublicId, "image", "avatar");
        return saved;
    }

    public Profile setSkills(String userId, Claims claims, List<String> skills) {
        Profile p = getOrCreate(userId, claims);
        if (skills == null) {
            p.skills = new java.util.ArrayList<>();
        } else {
            p.skills = skills.stream()
                    .filter(java.util.Objects::nonNull)
                    .map(String::strip)
                    .filter(s -> !s.isBlank())
                    .distinct()
                    .toList();
        }
        return save(p);
    }

    public List<Education> getEducation(String userId) { return educationRepository.findAllByUserIdOrderByStartDateDesc(userId); }
    public Education addEducation(String userId, EducationRequest r) {
        Education e = new Education(); e.id = UUID.randomUUID().toString(); e.userId = userId; e.school = r.school();
        e.degree = r.degree(); e.fieldOfStudy = r.fieldOfStudy(); e.description = r.description();
        e.startDate = r.startDate(); e.endDate = r.endDate(); e.isStudying = r.isStudying();
        return educationRepository.save(e);
    }
    public Education updateEducation(String userId, String id, EducationRequest r) {
        Education e = educationRepository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("Education not found"));
        e.school = r.school(); e.degree = r.degree(); e.fieldOfStudy = r.fieldOfStudy(); e.description = r.description();
        e.startDate = r.startDate(); e.endDate = r.endDate(); e.isStudying = r.isStudying();
        return educationRepository.save(e);
    }
    public void deleteEducation(String userId, String id) { educationRepository.delete(educationRepository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("Education not found"))); }

    public List<Experience> getExperience(String userId) { return experienceRepository.findAllByUserIdOrderByStartDateDesc(userId); }
    public Experience addExperience(String userId, ExperienceRequest r) {
        Experience e = new Experience(); e.id = UUID.randomUUID().toString(); e.userId = userId; e.company = r.company(); e.title = r.title();
        e.location = r.location(); e.description = r.description(); e.startDate = r.startDate(); e.endDate = r.endDate(); e.current = r.current(); return experienceRepository.save(e);
    }
    public Experience updateExperience(String userId, String id, ExperienceRequest r) {
        Experience e = experienceRepository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("Experience not found"));
        e.company = r.company(); e.title = r.title(); e.location = r.location(); e.description = r.description(); e.startDate = r.startDate(); e.endDate = r.endDate(); e.current = r.current(); return experienceRepository.save(e);
    }
    public void deleteExperience(String userId, String id) { experienceRepository.delete(experienceRepository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("Experience not found"))); }

    public List<Certificate> getCertificates(String userId) { return certificateRepository.findAllByUserIdOrderByIssuedAtDesc(userId); }
    public Certificate addCertificate(String userId, CertificateRequest r) {
        Certificate c = new Certificate(); c.id = UUID.randomUUID().toString(); c.userId = userId; c.name = r.name(); c.issuer = r.issuer();
        c.credentialId = r.credentialId(); c.credentialUrl = r.credentialUrl(); c.issuedAt = r.issuedAt(); c.expiresAt = r.expiresAt(); return certificateRepository.save(c);
    }
    public Certificate uploadCertificateAttachment(String userId, String id, MultipartFile file) {
        if (cloudinaryService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cloudinary service is not configured");
        }
        String contentType = validateCertificateAttachment(file);
        Certificate certificate = certificateRepository.findByUserIdAndId(userId, id)
                .orElseThrow(() -> notFound("Certificate not found"));

        boolean image = contentType.startsWith("image/");
        CloudinaryUploadResult result = image
                ? cloudinaryService.uploadImage(file, "certificates/" + userId)
                : cloudinaryService.uploadRaw(file, "certificates/" + userId);

        String previousPublicId = certificate.attachmentPublicId;
        String previousResourceType = certificate.attachmentResourceType;
        certificate.attachmentUrl = result.secureUrl();
        certificate.attachmentPublicId = result.publicId();
        certificate.attachmentResourceType = image ? "image" : "raw";
        certificate.attachmentFileName = safeFileName(file.getOriginalFilename());
        certificate.attachmentContentType = contentType;
        Certificate saved;
        try {
            saved = certificateRepository.save(certificate);
        } catch (RuntimeException ex) {
            deleteCloudinaryAsset(result.publicId(), image ? "image" : "raw", "unlinked certificate attachment");
            throw ex;
        }
        deleteCloudinaryAsset(previousPublicId, previousResourceType, "replaced certificate attachment");
        return saved;
    }

    public void deleteCertificateAttachment(String userId, String id) {
        Certificate certificate = certificateRepository.findByUserIdAndId(userId, id)
                .orElseThrow(() -> notFound("Certificate not found"));
        String publicId = certificate.attachmentPublicId;
        String resourceType = certificate.attachmentResourceType;
        certificate.attachmentUrl = null;
        certificate.attachmentPublicId = null;
        certificate.attachmentResourceType = null;
        certificate.attachmentFileName = null;
        certificate.attachmentContentType = null;
        certificateRepository.save(certificate);
        deleteCloudinaryAsset(publicId, resourceType, "certificate attachment");
    }

    public void deleteCertificate(String userId, String id) {
        Certificate certificate = certificateRepository.findByUserIdAndId(userId, id)
                .orElseThrow(() -> notFound("Certificate not found"));
        certificateRepository.delete(certificate);
        deleteCloudinaryAsset(certificate.attachmentPublicId, certificate.attachmentResourceType, "certificate attachment");
    }

    private String validateCertificateAttachment(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Certificate attachment is required");
        }
        if (file.getSize() > 5L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Certificate attachment must not exceed 5 MB");
        }
        String name = safeFileName(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        String contentType;
        if (name.endsWith(".pdf")) contentType = "application/pdf";
        else if (name.endsWith(".jpg") || name.endsWith(".jpeg")) contentType = "image/jpeg";
        else if (name.endsWith(".png")) contentType = "image/png";
        else if (name.endsWith(".webp")) contentType = "image/webp";
        else if (name.endsWith(".gif")) contentType = "image/gif";
        else throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PDF, JPEG, PNG, WEBP and GIF files are supported");

        try {
            byte[] bytes = file.getBytes();
            boolean valid = switch (contentType) {
                case "application/pdf" -> startsWith(bytes, 0x25, 0x50, 0x44, 0x46);
                case "image/jpeg" -> startsWith(bytes, 0xff, 0xd8, 0xff);
                case "image/png" -> startsWith(bytes, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a);
                case "image/webp" -> bytes.length >= 12 && startsWith(bytes, 0x52, 0x49, 0x46, 0x46)
                        && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
                case "image/gif" -> bytes.length >= 6 && startsWith(bytes, 0x47, 0x49, 0x46, 0x38)
                        && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a';
                default -> false;
            };
            if (!valid) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File content does not match its extension");
        } catch (java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read certificate attachment", ex);
        }
        return contentType;
    }

    private boolean startsWith(byte[] bytes, int... signature) {
        if (bytes.length < signature.length) return false;
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[i] & 0xff) != signature[i]) return false;
        }
        return true;
    }

    private String safeFileName(String original) {
        if (original == null || original.isBlank()) return "certificate";
        String base = original.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private Profile save(Profile p) { p.updatedAt = Instant.now(); return repository.save(p); }
    private List<String> normalizeList(List<String> values) {
        if (values == null) return new ArrayList<>();
        return values.stream()
                .filter(java.util.Objects::nonNull)
                .map(String::strip)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
    }
    private void deleteCloudinaryAsset(String publicId, String resourceType, String description) {
        if (publicId == null || publicId.isBlank() || cloudinaryService == null) return;
        try {
            cloudinaryService.delete(publicId, resourceType);
        } catch (Exception ex) {
            log.warn("[Avatar] Failed to delete {} on Cloudinary: {}", description, ex.getMessage());
        }
    }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
}
