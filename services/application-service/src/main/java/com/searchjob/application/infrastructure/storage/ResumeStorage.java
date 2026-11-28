package com.searchjob.application.infrastructure.storage;

import com.cloudinary.Cloudinary;
import com.searchjob.application.usecase.model.Resume;
import com.searchjob.application.usecase.gateway.ResumeSnapshotGateway;
import com.searchjob.application.usecase.model.UseCaseResults.Download;
import com.searchjob.application.domain.JobApplication;
import com.searchjob.application.domain.ApplicationException;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.time.Clock;
import java.util.*;

@Service
public class ResumeStorage implements ResumeSnapshotGateway {
    private static final Logger log = LoggerFactory.getLogger(ResumeStorage.class);
    private static final Map<String, Object> PRIVATE_RAW = Map.of("resource_type", "raw", "type", "authenticated");
    private final Cloudinary cloudinary;
    private final String cloudName;
    private final String folder;
    private final Clock clock;
    private final boolean enabled;

    public ResumeStorage(Cloudinary cloudinary, String cloudName, String folder, Clock clock) {
        this(cloudinary, cloudName, folder, clock, true);
    }

    @Autowired
    public ResumeStorage(Cloudinary cloudinary, @Value("${cloudinary.cloud-name:}") String cloudName,
            @Value("${cloudinary.folder-prefix:searchjob}") String folder, Clock clock,
            @Value("${app.storage.enabled:true}") boolean enabled) {
        if (enabled && (!cloudName.matches("[A-Za-z0-9_-]+") || !folder.matches("[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*")))
            throw new IllegalArgumentException("Invalid Cloudinary cloud name or folder prefix");
        this.enabled = enabled;
        this.cloudinary = cloudinary; this.cloudName = cloudName; this.folder = folder; this.clock = clock;
    }

    public String copy(UUID applicationId, UUID applicant, Resume resume) {
        requireEnabled();
        validate(applicant, resume);
        String extension = resume.contentType().equals("application/pdf") ? ".pdf" : ".docx";
        String key = folder + "/applications/" + applicationId + "/resume" + extension;
        Map<String, Object> options = new HashMap<>(PRIVATE_RAW);
        options.put("public_id", key);
        options.put("overwrite", false);
        options.put("unique_filename", false);
        try {
            // Cloudinary fetches the validated Profile URL and creates an independent private asset.
            var result = cloudinary.uploader().upload(resume.fileUrl(), options);
            if (!key.equals(result.get("public_id")) || !"raw".equals(result.get("resource_type"))
                    || !"authenticated".equals(result.get("type"))
                    || !(result.get("bytes") instanceof Number bytes) || bytes.longValue() != resume.sizeBytes())
                throw ApplicationException.unavailable("CV snapshot");
            return key;
        } catch (Exception e) {
            // A remote timeout can occur after the asset was created; cleanup uses our deterministic ID.
            discard(key);
            throw ApplicationException.unavailable("CV storage");
        }
    }

    private void validate(UUID applicant, Resume resume) {
        if (!applicant.equals(resume.userId()) || !"CLOUDINARY".equals(resume.storageProvider())
                || resume.cloudinaryPublicId() == null || resume.cloudinaryPublicId().isBlank()
                || resume.cloudinaryPublicId().contains("..") || resume.cloudinaryPublicId().contains("%")
                || resume.fileName() == null || resume.fileName().isBlank() || resume.fileName().length() > 255
                || resume.version() < 1 || resume.sizeBytes() <= 0 || resume.sizeBytes() > 5L * 1024 * 1024
                || !Set.of("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                        .contains(resume.contentType() == null ? "" : resume.contentType()))
            throw ApplicationException.unavailable("CV metadata");
        try {
            URI url = URI.create(resume.fileUrl());
            // Do not allow Profile metadata to turn the upload API into an arbitrary URL fetcher.
            String prefix = "/" + cloudName + "/raw/upload/";
            if (!"https".equals(url.getScheme()) || !"res.cloudinary.com".equals(url.getHost())
                    || url.getPort() != -1 || url.getUserInfo() != null || url.getQuery() != null || url.getFragment() != null
                    || !url.getPath().startsWith(prefix) || !url.getPath().endsWith("/" + resume.cloudinaryPublicId())
                    || !url.normalize().equals(url) || url.getRawPath().toLowerCase(Locale.ROOT).contains("%2f"))
                throw new IllegalArgumentException("Unexpected CV URL");
        } catch (RuntimeException e) { throw ApplicationException.unavailable("CV metadata"); }
    }

    public void discard(String key) {
        if (!enabled) return;
        try { cloudinary.uploader().destroy(key, PRIVATE_RAW); }
        catch (Exception e) { log.error("Unable to clean application CV snapshot {}; reconcile orphan assets", key, e); }
    }

    public Download download(JobApplication application) {
        requireEnabled();
        try {
            cloudinary.api().resource(application.getResumeObjectKey(), PRIVATE_RAW);
            var expiresAt = clock.instant().plusSeconds(300);
            Map<String, Object> options = new HashMap<>(PRIVATE_RAW);
            options.put("expires_at", expiresAt.getEpochSecond());
            options.put("attachment", true);
            // Raw public IDs already include their file extension; do not append it again.
            return new Download(cloudinary.privateDownload(application.getResumeObjectKey(), null, options), expiresAt);
        } catch (Exception e) { throw ApplicationException.unavailable("CV storage"); }
    }

    public void checkReady() {
        requireEnabled();
        try { cloudinary.api().ping(Map.of()); }
        catch (Exception e) { throw ApplicationException.unavailable("CV storage"); }
    }

    private void requireEnabled() {
        if (!enabled) throw ApplicationException.unavailable("CV storage");
    }
}
