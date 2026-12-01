import assert from "node:assert/strict";
import { test } from "node:test";
import { RecruiterResultsService } from "../dist/core/application/recruiter-results.service.js";
import { RecruiterAccessClient } from "../dist/adapters/out/application/recruiter-access.client.js";

const jobId = "123e4567-e89b-42d3-a456-426614174002";
const applicationId = "123e4567-e89b-42d3-a456-426614174003";
const otherId = "123e4567-e89b-42d3-a456-426614174004";

test("batch preserves application order and returns an explicit missing score", async () => {
    const access = { async requireJobAccess(job, token) {
        assert.equal(job, jobId);
        assert.equal(token, "Bearer recruiter");
    } };
    const db = { match_results: { async findMany() { return [{
        application_id: applicationId, score: { toString: () => "82.50" },
        details: { explanation: "Relevant experience" }, scored_at: new Date("2026-01-01T00:00:00Z"),
    }]; } } };
    const service = new RecruiterResultsService(db, access, { async requireAiMatching(token) {
        assert.equal(token, "Bearer recruiter");
    } });
    const results = await service.batch(jobId, [otherId, applicationId], "Bearer recruiter");
    assert.deepEqual(results.map(result => result.applicationId), [otherId, applicationId]);
    assert.equal(results[0].status, "NOT_SCORED");
    assert.equal(results[1].score, 82.5);
    assert.equal(results[1].details.explanation, "Relevant experience");
});

test("candidate token cannot read recruiter matching results", async () => {
    const originalFetch = globalThis.fetch;
    process.env.APPLICATION_SERVICE_URL = "http://localhost:3005";
    globalThis.fetch = async url => url.toString().includes("/recruiter/jobs/")
        ? { status: 403, ok: false }
        : { status: 200, ok: true, json: async () => ({ data: { jobId } }) };
    try {
        const access = new RecruiterAccessClient();
        const db = { match_results: { findMany: async () => { throw new Error("DB must not be read"); } } };
        const service = new RecruiterResultsService(db, access);
        await assert.rejects(service.one(applicationId, "Bearer candidate"), error => error.status === 403);
    } finally { globalThis.fetch = originalFetch; }
});
