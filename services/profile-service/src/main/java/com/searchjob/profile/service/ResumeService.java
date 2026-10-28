package com.searchjob.profile.service;

import com.searchjob.profile.entity.Resume;
import com.searchjob.profile.repository.ResumeRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CreateBucketRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadBucketRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ResumeService {
    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private final ResumeRepository repository;
    private final S3Client s3;
    private final String bucket;

    public ResumeService(ResumeRepository repository, S3Client s3,
                         @Value("${storage.resume-bucket}") String bucket) {
        this.repository = repository; this.s3 = s3; this.bucket = bucket;
    }

    public List<Resume> list(String userId) { return repository.findAllByUserIdOrderByCreatedAtDesc(userId); }
    public List<Resume> versions(String userId, String cvId) {
        String targetCvId = cvId;
        if (!repository.existsByUserIdAndCvId(userId, targetCvId)) {
            targetCvId = repository.findByUserIdAndId(userId, cvId)
                    .map(r -> r.cvId)
                    .orElseThrow(() -> notFound("CV not found"));
        }
        return repository.findAllByUserIdAndCvIdOrderByVersionDesc(userId, targetCvId);
    }
    public Resume get(String userId, String id) { return owned(userId, id); }

    public Resume upload(String userId, MultipartFile file, String cvId) {
        validate(file);
        String name = safeName(file.getOriginalFilename());
        String rootId = cvId;
        if (rootId == null) {
            rootId = UUID.randomUUID().toString();
        } else if (!repository.existsByUserIdAndCvId(userId, rootId)) {
            rootId = repository.findByUserIdAndId(userId, rootId)
                    .map(r -> r.cvId)
                    .orElse(rootId);
        }
        int version = repository.findTopByUserIdAndCvIdOrderByVersionDesc(userId, rootId)
                .map(existing -> existing.version + 1).orElse(1);
        String id = UUID.randomUUID().toString();
        String objectKey = userId + "/" + rootId + "/" + version + "-" + id + "-" + name;
        ensureBucket();
        try {
            s3.putObject(PutObjectRequest.builder().bucket(bucket).key(objectKey)
                    .contentType(file.getContentType() == null ? contentType(name) : file.getContentType()).build(),
                    RequestBody.fromInputStream(file.getInputStream(), file.getSize()));
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Unable to read uploaded file", ex);
        }
        Resume resume = new Resume();
        resume.id = id;
        resume.userId = userId;
        resume.cvId = rootId;
        resume.objectKey = objectKey;
        resume.fileName = name;
        resume.cvTitle = name.replaceFirst("[.][^.]+$", "").replace('_', ' ');
        resume.contentType = contentType(name);
        resume.sizeBytes = file.getSize();
        resume.version = version;
        resume.isDefault = repository.findAllByUserIdOrderByCreatedAtDesc(userId).isEmpty();
        resume.parsingStatus = "PENDING";
        resume.createdAt = Instant.now();
        if (resume.isDefault) repository.findAllByUserIdOrderByCreatedAtDesc(userId).forEach(existing -> {
            existing.isDefault=false; repository.save(existing);
        });
        return repository.save(resume);
    }

    public void setDefault(String userId, String id) {
        Resume target=owned(userId,id);
        repository.findAllByUserIdOrderByCreatedAtDesc(userId).forEach(resume -> {
            resume.isDefault=resume.id.equals(target.id); repository.save(resume);
        });
    }

    public void delete(String userId, String id) {
        Resume resume=owned(userId,id);
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(resume.objectKey).build());
        repository.delete(resume);
        if (resume.isDefault) repository.findAllByUserIdOrderByCreatedAtDesc(userId).stream().findFirst().ifPresent(next -> {
            next.isDefault=true; repository.save(next);
        });
    }

    private Resume owned(String userId, String id) {
        return repository.findByUserIdAndId(userId,id).orElseThrow(() -> notFound("CV not found"));
    }
    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"CV file is required");
        if (file.getSize() > MAX_FILE_SIZE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"CV file must not exceed 5 MB");
        String name=safeName(file.getOriginalFilename()).toLowerCase();
        if (!name.endsWith(".pdf") && !name.endsWith(".docx")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only PDF and DOCX files are supported");
        try {
            byte[] signature=file.getInputStream().readNBytes(4);
            boolean pdf=name.endsWith(".pdf") && signature.length==4 && signature[0]=='%' && signature[1]=='P' && signature[2]=='D' && signature[3]=='F';
            boolean docx=name.endsWith(".docx") && signature.length>=2 && signature[0]=='P' && signature[1]=='K';
            if (!pdf && !docx) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"File content does not match PDF or DOCX format");
        } catch (IOException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unable to read uploaded file",ex); }
    }
    private String safeName(String original) {
        if(original==null || original.isBlank()) return "resume";
        String base=original.replace('\\','/'); base=base.substring(base.lastIndexOf('/')+1);
        return base.replaceAll("[^A-Za-z0-9._-]", "_");
    }
    private String contentType(String name) { return name.toLowerCase().endsWith(".pdf") ? "application/pdf" : "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; }
    private void ensureBucket() {
        try { s3.headBucket(HeadBucketRequest.builder().bucket(bucket).build()); }
        catch(S3Exception ex) { if(ex.statusCode()!=404) throw ex; s3.createBucket(CreateBucketRequest.builder().bucket(bucket).build()); }
    }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND,message); }
}
