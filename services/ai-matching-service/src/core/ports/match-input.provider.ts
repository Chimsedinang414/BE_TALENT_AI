import type { MatchResult } from "../domain/match-result.js";

export interface MatchInput {
    cvDocument: Uint8Array;
    cvFileName: string;
    cvContentType: string;
    jobDescription: string;
}

export interface MatchInputProvider {
    getInput(matchResult: MatchResult): Promise<MatchInput>;
}
