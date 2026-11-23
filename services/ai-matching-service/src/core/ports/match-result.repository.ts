import type { MatchResult } from "../domain/match-result.js";

export interface MatchResultRepository {
    save(result: MatchResult): Promise<void>;
    findById(id: string): Promise<MatchResult | null>;
    findByApplicationId(applicationId: string): Promise<MatchResult | null>;
    findPreviewByInput(
        candidateId: string,
        jobId: string,
        cvId: string,
        jobVersion: number,
        cvHash: string,
        modelVersion: string,
    ): Promise<MatchResult | null>;
}
