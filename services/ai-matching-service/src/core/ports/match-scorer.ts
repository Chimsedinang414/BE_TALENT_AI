import type { MatchDetails } from "../domain/match-details.js";
import type { MatchInput } from "./match-input.provider.js";

export class ScorerUnavailableError extends Error {
    constructor(message = "AI server is unavailable") {
        super(message);
        this.name = "ScorerUnavailableError";
    }
}

export interface MatchScorer {
    score(input: MatchInput): Promise<MatchDetails>;
}
