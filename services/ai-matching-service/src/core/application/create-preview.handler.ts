import { randomUUID } from "node:crypto";
import { MatchResult, type MatchInputVersion, type MatchResultStatus } from "../domain/match-result.js";
import type { MatchResultRepository } from "../ports/match-result.repository.js";

export interface CreatePreviewRequest extends MatchInputVersion {
    candidateId: string;
    cvId: string;
    jobId: string;
}

export interface CreatePreviewResponse {
    matchId: string;
    status: MatchResultStatus;
}

export class CreatePreviewHandler {
    constructor(
        private readonly matchResultRepository: MatchResultRepository,
    ) {}

    async execute(
        request: CreatePreviewRequest,
    ): Promise<CreatePreviewResponse> {
        if (
            !request.candidateId?.trim() ||
            !request.cvId?.trim() ||
            !request.jobId?.trim() ||
            !Number.isInteger(request.jobVersion) || request.jobVersion < 1 ||
            !request.cvHash?.trim() || !request.modelVersion?.trim()
        ) {
            throw new Error("candidateId, cvId, jobId and input versions are required");
        }

        const existingPreview =
            await this.matchResultRepository.findPreviewByInput(
                request.candidateId,
                request.jobId,
                request.cvId,
                request.jobVersion,
                request.cvHash,
                request.modelVersion,
            );

        if (existingPreview && existingPreview.status !== "FAILED") {
            return {
                matchId: existingPreview.id,
                status: existingPreview.status,
            };
        }

        const newPreview = MatchResult.createPreview({
            id: randomUUID(),
            candidateId: request.candidateId,
            cvId: request.cvId,
            jobId: request.jobId,
            jobVersion: request.jobVersion,
            cvHash: request.cvHash,
            modelVersion: request.modelVersion,
        });
        await this.matchResultRepository.save(newPreview);

        return { matchId: newPreview.id, status: newPreview.status };
    }
}
