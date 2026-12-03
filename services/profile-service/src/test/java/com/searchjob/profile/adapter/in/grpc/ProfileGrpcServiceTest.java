package com.searchjob.profile.adapter.in.grpc;

import com.searchjob.profile.application.port.in.*;
import com.searchjob.profile.application.service.ApplicationProfileService;
import com.searchjob.profile.config.GrpcServerConfig;
import com.searchjob.profile.domain.exception.ResourceNotFoundException;
import com.searchjob.profile.domain.model.*;
import com.searchjob.profile.grpc.ProfileServiceGrpc;
import com.searchjob.profile.grpc.ProfileServiceProto.*;
import com.searchjob.profile.security.JwtClaimsVerifier;
import io.grpc.*;
import io.grpc.stub.MetadataUtils;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ProfileGrpcServiceTest {
    private static final String SECRET = "profile-grpc-tests-jwt-secret-at-least-32-bytes!";
    private static final String TOKEN = "profile-grpc-service-test-token-at-least-32";
    private static final String USER = UUID.randomUUID().toString(), RESUME = UUID.randomUUID().toString();
    private final ProfileUseCases profiles = mock(ProfileUseCases.class);
    private final ResumeUseCases resumes = mock(ResumeUseCases.class);
    private final EducationUseCases educations = mock(EducationUseCases.class);
    private final ExperienceUseCases experiences = mock(ExperienceUseCases.class);
    private final CertificateUseCases certificates = mock(CertificateUseCases.class);
    private GrpcServerConfig server;
    private ManagedChannel channel;
    private Profile profile;

    @BeforeEach void start() throws Exception {
        profile = Profile.createNew(new CandidateIdentity(USER, "candidate@example.com", "Candidate"), Instant.now());
        when(profiles.getOrCreateProfile(any())).thenReturn(profile);
        var resume = new Resume();
        resume.setId(RESUME); resume.setUserId(USER); resume.setFileUrl("https://example.com/selected.pdf");
        resume.setStorageProvider("CLOUDINARY"); resume.setCloudinaryPublicId("selected-version");
        resume.setFileName("selected.pdf"); resume.setContentType("application/pdf"); resume.setSizeBytes(123); resume.setVersion(3);
        when(resumes.getCandidateResume(USER, RESUME)).thenReturn(resume);
        when(educations.getEducation(USER)).thenReturn(List.of());
        when(experiences.getExperience(USER)).thenReturn(List.of());
        when(certificates.getCertificates(USER)).thenReturn(List.of());
        var service = new ProfileGrpcService(new ApplicationProfileService(profiles, resumes, educations, experiences, certificates));
        server = new GrpcServerConfig(service, "127.0.0.1", 0, TOKEN, true, "", "", new JwtClaimsVerifier(SECRET));
        server.start();
        channel = ManagedChannelBuilder.forAddress("127.0.0.1", server.port()).usePlaintext().build();
    }

    @AfterEach void stop() throws Exception {
        channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        server.stop();
        assertFalse(server.isRunning());
    }

    private String jwt(String role, Instant expiration) {
        return "Bearer " + Jwts.builder().subject(USER).claim("roles", List.of(role))
                .claim("email", "candidate@example.com").claim("displayName", "Candidate")
                .claim("avatarUrl", "https://example.com/avatar.jpg").expiration(Date.from(expiration))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }
    private ProfileServiceGrpc.ProfileServiceBlockingStub stub(String token, String bearer) {
        var metadata = new Metadata();
        if (token != null) metadata.put(Metadata.Key.of("x-service-token", Metadata.ASCII_STRING_MARSHALLER), token);
        if (bearer != null) metadata.put(Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER), bearer);
        return ProfileServiceGrpc.newBlockingStub(channel).withInterceptors(MetadataUtils.newAttachHeadersInterceptor(metadata))
                .withDeadlineAfter(3, TimeUnit.SECONDS);
    }
    private GetApplicationProfileSnapshotRequest request() {
        return GetApplicationProfileSnapshotRequest.newBuilder().setUserId(USER).setResumeId(RESUME).build();
    }
    private ProfileServiceGrpc.ProfileServiceBlockingStub candidate() { return stub(TOKEN, jwt("CANDIDATE", Instant.now().plusSeconds(60))); }

    @Test void returnsSelectedVersionAndPreservesAbsentFieldsAndEmptyLists() {
        var response = candidate().getApplicationProfileSnapshot(request());
        assertEquals(RESUME, response.getResume().getId()); assertEquals(3, response.getResume().getVersion());
        assertEquals("selected-version", response.getResume().getCloudinaryPublicId());
        assertEquals("Candidate", response.getCandidate().getFullName());
        assertFalse(response.getCandidate().hasYearsOfExperience());
        assertFalse(response.getCandidate().hasPhone()); assertFalse(response.getCandidate().hasAvatarUrl());
        assertTrue(response.getCandidate().getEducationsList().isEmpty());
        verify(resumes, times(1)).getCandidateResume(USER, RESUME);
        verify(profiles).getOrCreateProfile(argThat(identity -> USER.equals(identity.userId())
                && "candidate@example.com".equals(identity.email()) && "Candidate".equals(identity.displayName())
                && "https://example.com/avatar.jpg".equals(identity.avatarUrl()) && identity.bearerToken().startsWith("Bearer ")));
    }

    @Test void includesAllDetailSectionsAndDistinguishesZeroFromAbsentExperience() {
        var date = Instant.parse("2026-01-01T00:00:00Z");
        profile.setYearsOfExperience(0); profile.setAvatarUrl("https://example.com/avatar.jpg");
        when(educations.getEducation(USER)).thenReturn(List.of(Education.create(USER, "University", "Bachelor", "CS", null, date, null, true)));
        when(experiences.getExperience(USER)).thenReturn(List.of(Experience.create(USER, "Company", "Developer", "City", null, date, null, true)));
        var certificate = Certificate.create(USER, "Java", "Issuer", "credential", "https://example.com/credential", date, null);
        certificate.attachFile("https://example.com/cert.pdf", "private", "raw", "cert.pdf", "application/pdf");
        when(certificates.getCertificates(USER)).thenReturn(List.of(certificate));
        var c = candidate().getApplicationProfileSnapshot(request()).getCandidate();
        assertTrue(c.hasYearsOfExperience()); assertEquals(0, c.getYearsOfExperience());
        assertEquals("University", c.getEducations(0).getSchool()); assertTrue(c.getEducations(0).getIsStudying());
        assertEquals(date.toString(), c.getEducations(0).getStartDate()); assertFalse(c.getEducations(0).hasEndDate());
        assertEquals("Developer", c.getExperiences(0).getTitle()); assertTrue(c.getExperiences(0).getCurrent());
        assertEquals("cert.pdf", c.getCertificates(0).getAttachmentFileName()); assertFalse(c.getCertificates(0).hasExpiresAt());
    }

    @Test void missingOrInvalidServiceCredentialNeverReachesUseCases() {
        for (String token : Arrays.asList(null, "wrong")) {
            var ex = assertThrows(StatusRuntimeException.class, () -> stub(token, jwt("CANDIDATE", Instant.now().plusSeconds(60)))
                    .getApplicationProfileSnapshot(request()));
            assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
            assertEquals("SERVICE_UNAUTHENTICATED", ex.getTrailers().get(ProfileGrpcAuthInterceptor.ERROR_CODE));
        }
        verifyNoInteractions(resumes, profiles, educations, experiences, certificates);
    }

    @Test void missingExpiredOrInvalidCandidateTokenIsRejected() {
        for (String bearer : Arrays.asList(null, "Bearer invalid", jwt("CANDIDATE", Instant.now().minusSeconds(60)))) {
            var ex = assertThrows(StatusRuntimeException.class, () -> stub(TOKEN, bearer).getApplicationProfileSnapshot(request()));
            assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
            assertEquals("INVALID_TOKEN", ex.getTrailers().get(ProfileGrpcAuthInterceptor.ERROR_CODE));
        }
        verifyNoInteractions(resumes, profiles);
    }

    @Test void recruiterAndDifferentSubjectCannotReadCandidateSnapshot() {
        assertEquals(Status.Code.PERMISSION_DENIED, assertThrows(StatusRuntimeException.class,
                () -> stub(TOKEN, jwt("RECRUITER", Instant.now().plusSeconds(60))).getApplicationProfileSnapshot(request())).getStatus().getCode());
        var other = request().toBuilder().setUserId(UUID.randomUUID().toString()).build();
        assertEquals(Status.Code.PERMISSION_DENIED, assertThrows(StatusRuntimeException.class,
                () -> candidate().getApplicationProfileSnapshot(other)).getStatus().getCode());
        verifyNoInteractions(resumes, profiles);
    }

    @Test void unownedResumeIsNotFoundAndNoProfileIsCreated() {
        when(resumes.getCandidateResume(USER, RESUME)).thenThrow(new ResourceNotFoundException("Not owned"));
        var ex = assertThrows(StatusRuntimeException.class, () -> candidate().getApplicationProfileSnapshot(request()));
        assertEquals(Status.Code.NOT_FOUND, ex.getStatus().getCode());
        assertEquals("CV_NOT_FOUND", ex.getTrailers().get(ProfileGrpcAuthInterceptor.ERROR_CODE));
        verifyNoInteractions(profiles, educations, experiences, certificates);
    }

    @Test void incompleteProfileStopsBeforeLoadingDetails() {
        profile.setFullName(" ");
        var ex = assertThrows(StatusRuntimeException.class, () -> candidate().getApplicationProfileSnapshot(request()));
        assertEquals(Status.Code.FAILED_PRECONDITION, ex.getStatus().getCode());
        assertEquals("PROFILE_INCOMPLETE", ex.getTrailers().get(ProfileGrpcAuthInterceptor.ERROR_CODE));
        verifyNoInteractions(educations, experiences, certificates);
    }

    @Test void invalidResumeIdIsRejectedBeforeReadingData() {
        var ex = assertThrows(StatusRuntimeException.class, () -> candidate().getApplicationProfileSnapshot(request().toBuilder().setResumeId("bad").build()));
        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
        verifyNoInteractions(resumes, profiles);
    }

    @Test void failedDetailReadNeverReturnsAPartialSnapshot() {
        when(certificates.getCertificates(USER)).thenThrow(new IllegalStateException("storage unavailable"));
        var ex = assertThrows(StatusRuntimeException.class, () -> candidate().getApplicationProfileSnapshot(request()));
        assertEquals(Status.Code.UNAVAILABLE, ex.getStatus().getCode());
    }

    @Test void serverRejectsUnsafeConfiguration() {
        var service = new ProfileGrpcService(mock(ApplicationProfileUseCase.class));
        var verifier = new JwtClaimsVerifier(SECRET);
        assertThrows(IllegalArgumentException.class, () -> new GrpcServerConfig(service, "127.0.0.1", 0, TOKEN, false, "", "", verifier));
        assertThrows(IllegalArgumentException.class, () -> new GrpcServerConfig(service, "127.0.0.1", 0, "short", true, "", "", verifier));
        assertThrows(IllegalArgumentException.class, () -> new GrpcServerConfig(service, "127.0.0.1", 0, TOKEN, true, "cert", "key", verifier));
    }
}
