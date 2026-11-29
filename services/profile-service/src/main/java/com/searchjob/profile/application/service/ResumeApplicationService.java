package com.searchjob.profile.application.service;

import com.searchjob.profile.application.port.in.ResumeUseCases;
import com.searchjob.profile.application.port.in.UpdateResumeMetadataCommand;
import com.searchjob.profile.application.port.out.MediaStoragePort;
import com.searchjob.profile.application.port.out.ResumePersistencePort;
import com.searchjob.profile.domain.exception.MediaStorageException;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.FilePayload;
import com.searchjob.profile.domain.model.MediaUploadResult;
import com.searchjob.profile.domain.model.Resume;
import com.searchjob.profile.domain.service.DocumentFileValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Pure Java application service managing candidate resume uploads, versioning, and default selection.
 */
public class ResumeApplicationService implements ResumeUseCases {

    private static final Logger log = LoggerFactory.getLogger(ResumeApplicationService.class);
    private static final long PRESIGNED_URL_TTL_SECONDS = 300L;

    private final ResumePersistencePort resumePort;
    private final MediaStoragePort mediaStoragePort;

    public ResumeApplicationService(ResumePersistencePort resumePort, MediaStoragePort mediaStoragePort) {
        this.resumePort = resumePort;
        this.mediaStoragePort = mediaStoragePort;
    }

    @Override
    public List<Resume> listResumes(String userId) {
        return withSignedUrls(resumePort.findAllByUserIdOrderByCreatedAtDesc(userId));
    }

    @Override
    public List<Resume> listResumeVersions(String userId, String cvId) {
        String targetCvId = resolveTargetCvId(userId, cvId);
        return withSignedUrls(resumePort.findAllByUserIdAndCvIdOrderByVersionDesc(userId, targetCvId));
    }

    @Override
    public Resume getCandidateResume(String userId, String id) {
        return withSignedUrl(requireOwnedResume(userId, id));
    }

    @Override
    public Resume getResumeForRecruiter(String id) {
        return withSignedUrl(resumePort.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found")));
    }

    @Override
    public Resume uploadResume(String userId, FilePayload file, String cvId) {
        String contentType = DocumentFileValidator.validateAndDetectResumeContentType(file);
        String sanitizedFileName = DocumentFileValidator.sanitizeFileName(file.originalFilename(), "resume");
        String rootId = resolveOrAssignRootCvId(userId, cvId);

        int nextVersion = resumePort.findTopByUserIdAndCvIdOrderByVersionDesc(userId, rootId)
                .map(existing -> existing.getVersion() + 1)
                .orElse(1);

        MediaStoragePort storage = MediaStorageSupport.requireConfigured(mediaStoragePort);
        MediaUploadResult uploadResult = uploadRawToStorage(
                storage, file, userId,
                "Uploading resume to storage: user=" + userId + ", cvId=" + rootId
                        + ", version=" + nextVersion + ", file=" + sanitizedFileName,
                "Unable to upload resume to Cloudinary"
        );

        boolean markDefault = resumePort.findAllByUserIdOrderByCreatedAtDesc(userId).isEmpty();
        Resume resume = Resume.createUploaded(
                userId, rootId, nextVersion, uploadResult, sanitizedFileName,
                contentType, file.sizeBytes(), markDefault, Instant.now()
        );
        return withSignedUrl(resumePort.save(resume));
    }

    @Override
    public Resume updateResumeMetadata(String userId, String id, UpdateResumeMetadataCommand command) {
        Resume resume = requireOwnedResume(userId, id);
        if (command != null) {
            resume.updateTitleIfPresent(command.title());
            if (Boolean.TRUE.equals(command.isDefault()) && !resume.isDefault()) {
                setDefaultResume(userId, id);
                resume.setDefault(true);
            }
        }
        return withSignedUrl(resumePort.save(resume));
    }

    @Override
    public Resume replaceResumeFile(String userId, String id, FilePayload file, String title) {
        String contentType = DocumentFileValidator.validateAndDetectResumeContentType(file);
        Resume resume = requireOwnedResume(userId, id);
        MediaStoragePort storage = MediaStorageSupport.requireConfigured(mediaStoragePort);

        MediaStorageSupport.deleteSafely(storage, resume.getCloudinaryPublicId(), "raw", "old resume version", log);

        String sanitizedFileName = DocumentFileValidator.sanitizeFileName(file.originalFilename(), "resume");
        MediaUploadResult uploadResult = uploadRawToStorage(
                storage, file, userId,
                "Uploading replacement resume to storage: user=" + userId + ", cvId=" + resume.getCvId()
                        + ", file=" + sanitizedFileName,
                "Unable to upload replacement resume to Cloudinary"
        );

        resume.replaceFile(uploadResult, sanitizedFileName, contentType, file.sizeBytes(), title);
        return withSignedUrl(resumePort.save(resume));
    }

    @Override
    public void setDefaultResume(String userId, String id) {
        Resume target = requireOwnedResume(userId, id);
        for (Resume resume : resumePort.findAllByUserIdOrderByCreatedAtDesc(userId)) {
            boolean shouldBeDefault = resume.getId().equals(target.getId());
            resume.setDefault(shouldBeDefault);
            resumePort.save(resume);
        }
    }

    @Override
    public void deleteResume(String userId, String id) {
        Resume resume = requireOwnedResume(userId, id);
        MediaStorageSupport.deleteSafely(mediaStoragePort, resume.getCloudinaryPublicId(), "raw", "resume", log);
        resumePort.delete(resume);

        if (resume.isDefault()) {
            resumePort.findAllByUserIdOrderByCreatedAtDesc(userId).stream()
                    .findFirst()
                    .ifPresent(nextDefault -> {
                        nextDefault.setDefault(true);
                        resumePort.save(nextDefault);
                    });
        }
    }

    private Resume requireOwnedResume(String userId, String id) {
        return resumePort.findByUserIdAndId(userId, id)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found"));
    }

    private String resolveTargetCvId(String userId, String cvId) {
        if (resumePort.existsByUserIdAndCvId(userId, cvId)) {
            return cvId;
        }
        return resumePort.findByUserIdAndId(userId, cvId)
                .map(Resume::getCvId)
                .orElseThrow(() -> new ResourceNotFoundException("CV not found"));
    }

    private String resolveOrAssignRootCvId(String userId, String cvId) {
        if (cvId == null) {
            return UUID.randomUUID().toString();
        }
        return resolveTargetCvId(userId, cvId);
    }

    private MediaUploadResult uploadRawToStorage(MediaStoragePort storage, FilePayload file,
                                                 String userId, String infoMessage, String errorMessage) {
        try {
            log.info("[Storage] {}", infoMessage);
            return storage.uploadRaw(file, "resumes/" + userId);
        } catch (RuntimeException ex) {
            log.warn("[Storage] Cloudinary upload failed for user {}: {}", userId, ex.getMessage());
            throw new MediaStorageException(errorMessage, true, ex);
        }
    }

    private List<Resume> withSignedUrls(List<Resume> resumes) {
        resumes.forEach(this::withSignedUrl);
        return resumes;
    }

    private Resume withSignedUrl(Resume resume) {
        if (resume == null || mediaStoragePort == null) {
            return resume;
        }
        String publicId = resume.getCloudinaryPublicId();
        if (publicId == null || publicId.isBlank()) {
            return resume;
        }
        String signedUrl = mediaStoragePort.buildSignedRawUrl(publicId, PRESIGNED_URL_TTL_SECONDS);
        if (signedUrl != null && !signedUrl.isBlank()) {
            resume.setFileUrl(signedUrl);
        }
        return resume;
    }
}
