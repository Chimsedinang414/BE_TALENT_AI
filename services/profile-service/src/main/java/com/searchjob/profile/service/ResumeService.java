package com.searchjob.profile.service;

import com.searchjob.profile.cloudinary.CloudinaryService;
import com.searchjob.profile.cloudinary.CloudinaryUploadResult;
import com.searchjob.profile.entity.Resume;
import com.searchjob.profile.repository.ResumeRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ResumeService {
    private static final Logger log = LoggerFactory.getLogger(ResumeService.class);
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;

    private final ResumeRepository repository;
    private final CloudinaryService cloudinaryService;

    @Autowired
    public ResumeService(ResumeRepository repository, CloudinaryService cloudinaryService) {
        this.repository = repository;
        this.cloudinaryService = cloudinaryService;
    }

    public List<Resume> list(String userId) {
        return repository.findAllByUserIdOrderByCreatedAtDesc(userId);
    }

    public List<Resume> versions(String userId, String cvId) {
        String targetCvId = cvId;
        if (!repository.existsByUserIdAndCvId(userId, targetCvId)) {
            targetCvId = repository.findByUserIdAndId(userId, cvId)
                    .map(r -> r.cvId)
                    .orElseThrow(() -> notFound("CV not found"));
        }
        return repository.findAllByUserIdAndCvIdOrderByVersionDesc(userId, targetCvId);
    }

    public Resume get(String userId, String id) {
        return owned(userId, id);
    }

    /**
     * Lấy thông tin chi tiết CV dành cho Nhà tuyển dụng hoặc Admin
     * (yêu cầu quyền ROLE_RECRUITER hoặc ROLE_ADMIN đã xác thực qua JWT, không yêu cầu trùng khớp userId của Candidate).
     */
    public Resume getForRecruiter(String id) {
        return repository.findById(id).orElseThrow(() -> notFound("CV not found"));
    }

    public Resume getPublic(String id) {
        return getForRecruiter(id);
    }

    /**
     * Chỉnh sửa thông tin metadata của CV (tiêu đề, đặt làm mặc định).
     */
    public Resume update(String userId, String id, String title, Boolean isDefault) {
        Resume resume = owned(userId, id);
        if (title != null && !title.isBlank()) {
            resume.cvTitle = title.trim();
        }
        if (isDefault != null && isDefault && !resume.isDefault) {
            setDefault(userId, id);
            resume.isDefault = true;
        }
        return repository.save(resume);
    }

    /**
     * Cập nhật / thay thế file CV mới trên Cloudinary và cập nhật metadata tương ứng.
     */
    public Resume updateFile(String userId, String id, MultipartFile file, String title) {
        validate(file);
        Resume resume = owned(userId, id);

        if (cloudinaryService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cloudinary service is not configured");
        }

        // 1. Xóa file cũ khỏi Cloudinary nếu có
        if (resume.cloudinaryPublicId != null && !resume.cloudinaryPublicId.isBlank()) {
            try {
                log.info("[Storage] Deleting old resume version from Cloudinary: publicId={}", resume.cloudinaryPublicId);
                cloudinaryService.delete(resume.cloudinaryPublicId, "raw");
            } catch (Exception ex) {
                log.warn("[Storage] Failed to delete old resume from Cloudinary: {}", ex.getMessage());
            }
        }

        // 2. Tải lên file mới
        String name = safeName(file.getOriginalFilename());
        CloudinaryUploadResult uploadResult;
        try {
            log.info("[Storage] Uploading replacement resume to Cloudinary: user={}, cvId={}, file={}",
                    userId, resume.cvId, name);
            uploadResult = cloudinaryService.uploadRaw(file, "resumes/" + userId);
        } catch (Exception ex) {
            log.warn("[Storage] Cloudinary replacement upload failed for user {}: {}", userId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to upload replacement resume to Cloudinary", ex);
        }

        resume.fileUrl = uploadResult.secureUrl();
        resume.storageProvider = "CLOUDINARY";
        resume.cloudinaryPublicId = uploadResult.publicId();
        resume.fileName = name;
        if (title != null && !title.isBlank()) {
            resume.cvTitle = title.trim();
        } else if (resume.cvTitle == null || resume.cvTitle.isBlank()) {
            resume.cvTitle = name.replaceFirst("[.][^.]+$", "").replace('_', ' ');
        }
        resume.contentType = contentType(name);
        resume.sizeBytes = file.getSize();

        return repository.save(resume);
    }

    public Resume upload(String userId, MultipartFile file, String cvId) {
        validate(file);
        String name = safeName(file.getOriginalFilename());
        String rootId = cvId;
        if (rootId == null) {
            rootId = UUID.randomUUID().toString();
        } else if (!repository.existsByUserIdAndCvId(userId, rootId)) {
            rootId = repository.findByUserIdAndId(userId, rootId)
                    .map(r -> r.cvId)
                    .orElseThrow(() -> notFound("CV not found"));
        }

        int version = repository.findTopByUserIdAndCvIdOrderByVersionDesc(userId, rootId)
                .map(existing -> existing.version + 1).orElse(1);
        String id = UUID.randomUUID().toString();

        if (cloudinaryService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Cloudinary service is not configured");
        }

        CloudinaryUploadResult uploadResult;
        try {
            log.info("[Storage] Uploading resume to Cloudinary: user={}, cvId={}, version={}, file={}",
                    userId, rootId, version, name);
            uploadResult = cloudinaryService.uploadRaw(file, "resumes/" + userId);
        } catch (Exception ex) {
            log.warn("[Storage] Cloudinary upload failed for user {}: {}", userId, ex.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Unable to upload resume to Cloudinary", ex);
        }

        Resume resume = new Resume();
        resume.id = id;
        resume.userId = userId;
        resume.cvId = rootId;
        resume.fileUrl = uploadResult.secureUrl();
        resume.storageProvider = "CLOUDINARY";
        resume.cloudinaryPublicId = uploadResult.publicId();
        resume.fileName = name;
        resume.cvTitle = name.replaceFirst("[.][^.]+$", "").replace('_', ' ');
        resume.contentType = contentType(name);
        resume.sizeBytes = file.getSize();
        resume.version = version;
        resume.isDefault = repository.findAllByUserIdOrderByCreatedAtDesc(userId).isEmpty();
        resume.parsingStatus = "PENDING";
        resume.createdAt = Instant.now();

        if (resume.isDefault) {
            repository.findAllByUserIdOrderByCreatedAtDesc(userId).forEach(existing -> {
                existing.isDefault = false;
                repository.save(existing);
            });
        }

        return repository.save(resume);
    }

    public void setDefault(String userId, String id) {
        Resume target = owned(userId, id);
        repository.findAllByUserIdOrderByCreatedAtDesc(userId).forEach(resume -> {
            resume.isDefault = resume.id.equals(target.id);
            repository.save(resume);
        });
    }

    public void delete(String userId, String id) {
        Resume resume = owned(userId, id);

        // 1. Xóa trên Cloudinary nếu file được lưu trên Cloudinary
        if (resume.cloudinaryPublicId != null && !resume.cloudinaryPublicId.isBlank() && cloudinaryService != null) {
            try {
                log.info("[Storage] Deleting resume from Cloudinary: publicId={}", resume.cloudinaryPublicId);
                cloudinaryService.delete(resume.cloudinaryPublicId, "raw");
            } catch (Exception ex) {
                log.warn("[Storage] Failed to delete resume from Cloudinary: {}", ex.getMessage());
            }
        }

        repository.delete(resume);

        if (resume.isDefault) {
            repository.findAllByUserIdOrderByCreatedAtDesc(userId).stream().findFirst().ifPresent(next -> {
                next.isDefault = true;
                repository.save(next);
            });
        }
    }

    private Resume owned(String userId, String id) {
        return repository.findByUserIdAndId(userId, id).orElseThrow(() -> notFound("CV not found"));
    }

    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CV file is required");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "CV file must not exceed 5 MB");
        }
        String name = safeName(file.getOriginalFilename()).toLowerCase();
        if (!name.endsWith(".pdf") && !name.endsWith(".docx")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PDF and DOCX files are supported");
        }
        try {
            // Use file.getBytes() instead of file.getInputStream().readNBytes(4)
            // to avoid consuming the InputStream. On production runtime,
            // StandardMultipartFile.getInputStream() may return a single-use stream;
            // reading from it here would cause the subsequent Cloudinary upload
            // to receive a truncated/corrupt file (missing the first 4 bytes).
            byte[] allBytes = file.getBytes();
            if (allBytes.length < 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File content is too small to be a valid document");
            }
            boolean pdf = name.endsWith(".pdf")
                    && allBytes[0] == '%' && allBytes[1] == 'P'
                    && allBytes[2] == 'D' && allBytes[3] == 'F';
            boolean docx = name.endsWith(".docx")
                    && allBytes.length >= 2
                    && allBytes[0] == 'P' && allBytes[1] == 'K';
            if (!pdf && !docx) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File content does not match PDF or DOCX format");
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read uploaded file", ex);
        }
    }

    private String safeName(String original) {
        if (original == null || original.isBlank()) return "resume";
        String base = original.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private String contentType(String name) {
        return name.toLowerCase().endsWith(".pdf")
                ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    }

    private ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
