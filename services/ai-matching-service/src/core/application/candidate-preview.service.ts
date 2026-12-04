import { BadRequestException, ForbiddenException, Inject, Injectable, NotFoundException, ServiceUnavailableException, UnauthorizedException } from "@nestjs/common";
import { randomUUID } from "node:crypto";
import { getMatchingModelVersion } from "../../config/matching-model-version.js";
import { scoreAndFinalize } from "./matching-scoring.service.js";
import { MatchResult } from "../domain/match-result.js";
import type { CandidateResumeProvider } from "../ports/candidate-resume.provider.js";
import type { CurrentJobProvider } from "../ports/current-job.provider.js";
import type { MatchResultRepository } from "../ports/match-result.repository.js";
import { ScorerPermanentError, ScorerUnavailableError, type MatchScorer } from "../ports/match-scorer.js";
import { CANDIDATE_RESUME_PROVIDER, CURRENT_JOB_PROVIDER, MATCH_RESULT_REPOSITORY, MATCH_SCORER } from "../ports/tokens.js";

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

@Injectable()
export class CandidatePreviewService {
    private readonly modelVersion = getMatchingModelVersion();

    constructor(
        @Inject(MATCH_RESULT_REPOSITORY) private readonly results: MatchResultRepository,
        @Inject(CANDIDATE_RESUME_PROVIDER) private readonly resumes: CandidateResumeProvider,
        @Inject(CURRENT_JOB_PROVIDER) private readonly jobs: CurrentJobProvider,
        @Inject(MATCH_SCORER) private readonly scorer: MatchScorer,
    ) {}

    async create(cvId: string, jobId: string, bearer: string) {
        if (!UUID_PATTERN.test(cvId) || !UUID_PATTERN.test(jobId)) {
            throw new BadRequestException("cvId and jobId must be UUIDs");
        }
        if (!bearer?.startsWith("Bearer ")) throw new UnauthorizedException();

        const resume = await this.resumes.getOwnedResume(cvId, bearer);
        const resumeId = resume.id;
        const originalCvId = resume.cvId ?? resumeId;
        const job = await this.jobs.getCurrentJob(jobId);
        if (job.version < 0) throw new BadRequestException("Job version is invalid for matching");
        const cv = await this.resumes.download(resume);
        const existing = await this.results.findPreviewByInput(
            resume.userId, jobId, resumeId, job.version, cv.hash, this.modelVersion,
        );
        if (existing?.status === "SCORED") return this.toResponse(existing, originalCvId);
        if (existing?.status === "PENDING") {
            // Preview now scores inside the request; an old PENDING row has no worker.
            existing.markFailed("INTERRUPTED");
            await this.results.save(existing);
        }

        const result = MatchResult.createPreview({
            id: randomUUID(),
            candidateId: resume.userId,
            cvId: resumeId,
            jobId,
            jobVersion: job.version,
            cvHash: cv.hash,
            modelVersion: this.modelVersion,
        });
        let aiUnavailable = false;
        try {
            const details = await scoreAndFinalize(this.scorer, {
                cvDocument: cv.document,
                cvFileName: resume.fileName,
                cvContentType: resume.contentType,
                jobDescription: job.jobDescription,
                jobVersion: job.version,
            });
            result.markScored(details);
        } catch (error) {
            if (error instanceof ScorerPermanentError || !(error instanceof ScorerUnavailableError)) throw error;
            result.markFailed("AI_UNAVAILABLE");
            aiUnavailable = true;
        }

        try {
            await this.results.save(result);
        } catch (error) {
            const concurrentResult = await this.results.findPreviewByInput(
                resume.userId, jobId, resumeId, job.version, cv.hash, this.modelVersion,
            );
            if (concurrentResult) return this.toResponse(concurrentResult, originalCvId);
            throw error;
        }
        if (aiUnavailable) throw new ServiceUnavailableException({ code: "AI_UNAVAILABLE", matchId: result.id });
        return this.toResponse(result, originalCvId);
    }

    async get(matchId: string, bearer: string) {
        if (!UUID_PATTERN.test(matchId)) throw new BadRequestException("matchId must be a UUID");
        if (!bearer?.startsWith("Bearer ")) throw new UnauthorizedException();
        const result = await this.results.findById(matchId);
        if (!result || result.type !== "PREVIEW") throw new NotFoundException("Preview not found");
        const resume = await this.resumes.getOwnedResume(result.cvId, bearer);
        if (resume.userId !== result.candidateId) throw new ForbiddenException();
        return this.toResponse(result, resume.cvId ?? resume.id);
    }

    private toResponse(result: MatchResult, originalCvId: string) {
        return {
            matchId: result.id,
            cvId: originalCvId,
            resumeVersionId: result.cvId,
            jobId: result.jobId,
            jobVersion: result.jobVersion,
            status: result.status,
            ...(result.details ?? {}),
            ...(result.errorCode ? { errorCode: result.errorCode } : {}),
        };
    }
}
