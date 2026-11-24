import { Injectable } from "@nestjs/common";
import { isValidMatchDetails, type MatchDetails } from "../../../core/domain/match-details.js";
import type { MatchInput } from "../../../core/ports/match-input.provider.js";
import { ScorerUnavailableError, type MatchScorer } from "../../../core/ports/match-scorer.js";

@Injectable()
export class AiServerScorer implements MatchScorer {
    private readonly endpoint: string;
    private readonly token: string;

    constructor() {
        this.endpoint = process.env.AI_SERVER_URL ?? "https://desktop-agintgj.taile09949.ts.net/api/v1/match";
        this.token = process.env.AI_SERVER_TOKEN ?? "";
        if (!this.token) throw new Error("AI_SERVER_TOKEN is required");
        if (!["http:", "https:"].includes(new URL(this.endpoint).protocol)) {
            throw new Error("AI_SERVER_URL must be HTTP or HTTPS");
        }
    }

    async score(input: MatchInput): Promise<MatchDetails> {
        const form = new FormData();
        form.append("cv", new Blob([new Uint8Array(input.cvDocument)], {
            type: input.cvContentType,
        }), input.cvFileName);
        form.append("jd_text", input.jobDescription);

        let response: Response;
        try {
            response = await fetch(this.endpoint, {
                method: "POST",
                headers: { authorization: `Bearer ${this.token}` },
                body: form,
                signal: AbortSignal.timeout(60000),
            });
        } catch {
            throw new ScorerUnavailableError();
        }
        if (!response.ok) throw new ScorerUnavailableError(`AI server returned ${response.status}`);

        let body: unknown;
        try {
            body = await response.json();
        } catch {
            throw new ScorerUnavailableError("AI server returned no JSON result");
        }
        if (!body || typeof body !== "object") {
            throw new ScorerUnavailableError("AI server returned an invalid result");
        }
        const result = body as MatchDetails;
        const details: MatchDetails = {
            score: result.score,
            semantic_score: result.semantic_score,
            skill_score: result.skill_score,
            matched_skills: result.matched_skills,
            missing_skills: result.missing_skills,
            explanation: result.explanation,
            field_scores: result.field_scores,
        };
        if (!isValidMatchDetails(details)) {
            throw new ScorerUnavailableError("AI server returned an invalid result");
        }
        return details;
    }
}
