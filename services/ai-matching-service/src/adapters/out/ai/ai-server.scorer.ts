import { Injectable, Logger } from "@nestjs/common";
import { isValidMatchDetails, type MatchDetails } from "../../../core/domain/match-details.js";
import type { MatchInput } from "../../../core/ports/match-input.provider.js";
import { ScorerPermanentError, ScorerUnavailableError, type MatchScorer } from "../../../core/ports/match-scorer.js";

@Injectable()
export class AiServerScorer implements MatchScorer {
    private readonly log = new Logger(AiServerScorer.name);
    private readonly endpoint: string;
    private readonly token: string;
    private readonly timeoutMs: number;
    private failures = 0;
    private openUntil = 0;
    readonly metrics = { failures: 0, calls: 0 };
    get breakerState(): "open" | "closed" { return Date.now() < this.openUntil ? "open" : "closed"; }

    constructor() {
        this.endpoint = process.env.AI_SERVER_URL ?? "https://desktop-agintgj.taile09949.ts.net/api/v1/match";
        this.token = process.env.AI_SERVER_TOKEN ?? "";
        this.timeoutMs = Number(process.env.AI_TIMEOUT_MS ?? 60000);
        if (!Number.isSafeInteger(this.timeoutMs) || this.timeoutMs <= 0) {
            throw new Error("AI_TIMEOUT_MS must be a positive integer");
        }
        if (!this.token) throw new Error("AI_SERVER_TOKEN is required");
        if (!["http:", "https:"].includes(new URL(this.endpoint).protocol)) {
            throw new Error("AI_SERVER_URL must be HTTP or HTTPS");
        }
    }

    async score(input: MatchInput): Promise<MatchDetails> {
        if (this.breakerState === "open") throw new ScorerUnavailableError("AI circuit breaker is open");
        const form = new FormData();
        form.append("cv", new Blob([new Uint8Array(input.cvDocument)], {
            type: input.cvContentType,
        }), input.cvFileName);
        form.append("jd_text", input.jobDescription);

        let response: Response | undefined;
        // One deadline for the entire operation, including retries and response body.
        const signal = AbortSignal.timeout(this.timeoutMs);
        for (let attempt = 0; attempt < 3; attempt++) {
            if (signal.aborted) throw new ScorerUnavailableError("AI scoring timed out");
            this.metrics.calls++;
            const startedAt = Date.now();
            try {
                response = await fetch(this.endpoint, {
                    method: "POST",
                    headers: { authorization: `Bearer ${this.token}` },
                    body: form,
                    signal,
                });
                this.log.log(`stage=ai_http_response attempt=${attempt + 1} status=${response.status} duration_ms=${Date.now() - startedAt}`);
                if (response.ok) break;
                if (response.status >= 400 && response.status < 500 && response.status !== 429) {
                    this.failures = 0;
                    throw new ScorerPermanentError(`AI server returned ${response.status}`);
                }
            } catch (error) {
                if (error instanceof ScorerPermanentError) throw error;
                const cause = error instanceof Error && "cause" in error ? error.cause : undefined;
                const causeCode = cause && typeof cause === "object" && "code" in cause ? String(cause.code) : "none";
                this.log.warn(`stage=ai_http_error attempt=${attempt + 1} duration_ms=${Date.now() - startedAt} name=${error instanceof Error ? error.name : "unknown"} cause_code=${causeCode} message=${error instanceof Error ? error.message : String(error)}`);
                response = undefined;
                // The AI server may still be computing after the client disconnects.
                // Retrying a timeout would start another copy of that expensive task.
                if (signal.aborted || (error instanceof Error && ["TimeoutError", "AbortError"].includes(error.name))) {
                    this.metrics.failures++;
                    this.failures++;
                    if (this.failures >= 5) this.openUntil = Date.now() + 30000;
                    throw new ScorerUnavailableError("AI scoring timed out");
                }
            }
            this.metrics.failures++;
            this.failures++;
            if (this.failures >= 5) {
                this.openUntil = Date.now() + 30000;
                throw new ScorerUnavailableError("AI circuit breaker is open");
            }
            if (attempt < 2) await new Promise(resolve => setTimeout(resolve, 250 * 2 ** attempt));
        }
        if (!response?.ok) throw new ScorerUnavailableError(`AI server returned ${response?.status ?? "no response"}`);
        this.failures = 0;

        let body: unknown;
        try {
            body = await response.json();
        } catch (error) {
            if (signal.aborted || (error instanceof Error && ["TimeoutError", "AbortError"].includes(error.name))) {
                throw new ScorerUnavailableError("AI scoring timed out");
            }
            throw new ScorerPermanentError("AI server returned no JSON result");
        }
        if (!body || typeof body !== "object") {
            throw new ScorerPermanentError("AI server returned an invalid result");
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
            throw new ScorerPermanentError("AI server returned an invalid result");
        }
        return details;
    }
}
