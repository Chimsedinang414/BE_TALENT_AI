import { Injectable } from "@nestjs/common";
import { AiServerScorer } from "../../adapters/out/ai/ai-server.scorer.js";
import type { MatchDetails } from "../domain/match-details.js";
import type { MatchInput } from "../ports/match-input.provider.js";
import type { MatchScorer } from "../ports/match-scorer.js";

export async function scoreAndFinalize(scorer: MatchScorer, input: MatchInput): Promise<MatchDetails> {
    const result = await scorer.score(input);
    return { ...result, score: Math.round(result.score * 100) / 100 };
}

@Injectable()
export class MatchingScoringService {
    constructor(private readonly scorer: AiServerScorer) {}

    async score(input: MatchInput): Promise<MatchDetails> {
        return scoreAndFinalize(this.scorer, input);
    }
}
