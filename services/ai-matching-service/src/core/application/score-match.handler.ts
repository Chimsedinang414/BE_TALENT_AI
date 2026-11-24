import type { MatchResult } from "../domain/match-result.js";
import type { MatchInputProvider } from "../ports/match-input.provider.js";
import type { MatchResultRepository } from "../ports/match-result.repository.js";
import {
    ScorerUnavailableError,
    type MatchScorer,
} from "../ports/match-scorer.js";

export class ScoreMatchHandler {
    constructor(
        private readonly matchResultRepository: MatchResultRepository,
        private readonly matchInputProvider: MatchInputProvider,
        private readonly matchScorer: MatchScorer,
    ) {}

    async execute(matchId: string): Promise<MatchResult> {
        const matchResult = await this.matchResultRepository.findById(matchId);
        if (!matchResult) {
            throw new Error(`Match result ${matchId} was not found`);
        }
        if (matchResult.status !== "PENDING") {
            return matchResult;
        }

        // Input errors remain visible to the caller; they are not AI outages.
        const input = await this.matchInputProvider.getInput(matchResult);
        if (input.jobVersion !== matchResult.jobVersion) {
            throw new Error("Job version changed; create a new match result before scoring");
        }

        try {
            const details = await this.matchScorer.score(input);
            matchResult.markScored(details);
        } catch (error) {
            if (!(error instanceof ScorerUnavailableError)) {
                throw error;
            }
            matchResult.markFailed("AI_UNAVAILABLE");
        }

        await this.matchResultRepository.save(matchResult);
        return matchResult;
    }
}
