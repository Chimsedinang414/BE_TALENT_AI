package com.searchjob.application.service;

import com.searchjob.application.client.ProfileCompanyClient.Resume;
import com.searchjob.application.dto.Responses.Download;
import com.searchjob.application.entity.JobApplication;
import com.searchjob.application.exception.ApplicationException;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.core.exception.SdkException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Service
public class ResumeStorage {
    private static final Logger log = LoggerFactory.getLogger(ResumeStorage.class);
    private final S3Client s3;
    private final S3Presigner signer;
    private final String sourceBucket;
    private final String targetBucket;
    private final Clock clock;
    public ResumeStorage(S3Client s3, S3Presigner signer, @Value("${storage.resume-bucket}") String sourceBucket,
                         @Value("${storage.application-bucket}") String targetBucket, Clock clock) {
        if (sourceBucket.equals(targetBucket)) throw new IllegalArgumentException("Application snapshots require a separate bucket");
        this.s3=s3; this.signer=signer; this.sourceBucket=sourceBucket; this.targetBucket=targetBucket; this.clock=clock;
    }
    public String copy(UUID applicationId, UUID applicant, Resume resume) {
        if (resume.objectKey() == null || !resume.objectKey().startsWith(applicant + "/") || resume.objectKey().contains("..")
                || resume.fileName() == null || resume.fileName().isBlank() || resume.fileName().length() > 255
                || resume.version() < 1 || resume.sizeBytes() <= 0 || resume.sizeBytes() > 5L * 1024 * 1024
                || !Set.of("application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document").contains(resume.contentType() == null ? "" : resume.contentType()))
            throw ApplicationException.unavailable("CV metadata");
        String key = "applications/" + applicationId + "/resume";
        try {
            var head = s3.headObject(HeadObjectRequest.builder().bucket(sourceBucket).key(resume.objectKey()).build());
            if (head.contentLength() != resume.sizeBytes()) throw ApplicationException.unavailable("CV file");
            String source = URLEncoder.encode(sourceBucket + "/" + resume.objectKey(), StandardCharsets.UTF_8).replace("+", "%20").replace("%2F", "/");
            s3.copyObject(CopyObjectRequest.builder().copySource(source).copySourceIfMatch(head.eTag())
                    .destinationBucket(targetBucket).destinationKey(key).build());
            return key;
        } catch (SdkException e) { throw ApplicationException.unavailable("CV storage"); }
    }
    public void discard(String key) {
        try { s3.deleteObject(DeleteObjectRequest.builder().bucket(targetBucket).key(key).build()); }
        catch (SdkException e) { log.error("Unable to clean application CV snapshot key={}; reconcile orphan objects", key, e); }
    }
    public Download download(JobApplication application) {
        try {
            s3.headObject(HeadObjectRequest.builder().bucket(targetBucket).key(application.getResumeObjectKey()).build());
            var request = GetObjectRequest.builder().bucket(targetBucket).key(application.getResumeObjectKey())
                    .responseContentType(application.getResumeContentType())
                    .responseContentDisposition("attachment; filename=\"" + application.getResumeFileName().replaceAll("[^A-Za-z0-9._-]", "_") + "\"").build();
            String url = signer.presignGetObject(GetObjectPresignRequest.builder().signatureDuration(Duration.ofMinutes(5))
                    .getObjectRequest(request).build()).url().toString();
            return new Download(url, clock.instant().plusSeconds(300));
        } catch (SdkException e) { throw ApplicationException.unavailable("CV storage"); }
    }
    public void checkReady() { s3.headBucket(HeadBucketRequest.builder().bucket(targetBucket).build()); }
}
