import assert from "node:assert/strict";
import { test } from "node:test";
import { AiServerScorer } from "../dist/adapters/out/ai/ai-server.scorer.js";
import { ScorerPermanentError } from "../dist/core/ports/match-scorer.js";

const input = { cvDocument: new Uint8Array([1]), cvFileName: "cv.pdf",
    cvContentType: "application/pdf", jobDescription: "Java", jobVersion: 1 };
const details = { score: 75, semantic_score: 70, skill_score: 80,
    matched_skills: [], missing_skills: [], explanation: "ok", field_scores: {} };

test("AI client retries 429 and returns a valid score", async () => {
    process.env.AI_SERVER_URL = "https://example.test/match";
    process.env.AI_SERVER_TOKEN = "token";
    const originalFetch = globalThis.fetch;
    let calls = 0;
    globalThis.fetch = async () => {
        calls++;
        return calls === 1 ? { ok: false, status: 429 } : { ok: true, json: async () => details };
    };
    try {
        assert.equal((await new AiServerScorer().score(input)).score, 75);
        assert.equal(calls, 2);
    } finally { globalThis.fetch = originalFetch; }
});

test("AI client treats 4xx as permanent and does not retry", async () => {
    process.env.AI_SERVER_URL = "https://example.test/match";
    process.env.AI_SERVER_TOKEN = "token";
    const originalFetch = globalThis.fetch;
    let calls = 0;
    globalThis.fetch = async () => { calls++; return { ok: false, status: 400 }; };
    try {
        await assert.rejects(new AiServerScorer().score(input), ScorerPermanentError);
        assert.equal(calls, 1);
    } finally { globalThis.fetch = originalFetch; }
});
