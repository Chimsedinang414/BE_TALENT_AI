import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { test } from "node:test";
import { ApplicationEventMatchingService } from "../dist/core/application/application-event-matching.service.js";
import { MatchResult } from "../dist/core/domain/match-result.js";

const applicationId = "123e4567-e89b-42d3-a456-426614174001";
const applicantId = "123e4567-e89b-42d3-a456-426614174002";
const jobId = "123e4567-e89b-42d3-a456-426614174003";
const cvId = "123e4567-e89b-42d3-a456-426614174004";
const eventId = "123e4567-e89b-42d3-a456-426614174005";
const document = new Uint8Array([1, 2, 3]);
const cvHash = createHash("sha256").update(document).digest("hex");
const details = {
    score: 82.5,
    semantic_score: 80,
    skill_score: 85,
    matched_skills: ["TypeScript"],
    missing_skills: [],
    explanation: "Good match",
    field_scores: {},
};
const event = {
    event_id: eventId,
    event_type: "application.created",
    payload: { application_id: applicationId, applicant_id: applicantId, job_id: jobId },
};

function setup(preview) {
    const inserted = [];
    let scoreCalls = 0;
    const db = {
        async $queryRaw() { return []; },
        async $transaction(callback) {
            return callback({
                async $executeRaw(strings, ...values) {
                    inserted.push({ sql: strings.join("?"), values });
                    return 1;
                },
            });
        },
    };
    const inputs = {
        async getApplicationInput(id, job) {
            assert.equal(id, applicationId);
            assert.equal(job, jobId);
            return {
                cvId,
                applicantId,
                input: {
                    cvDocument: document,
                    cvFileName: "cv.pdf",
                    cvContentType: "application/pdf",
                    jobDescription: "Job description",
                    jobVersion: 3,
                },
            };
        },
    };
    const matching = {
        async score() { scoreCalls++; return details; },
    };
    const results = {
        async findPreviewByInput(candidate, job, cv, jobVersion, hash, modelVersion) {
            assert.deepEqual(
                [candidate, job, cv, jobVersion, hash, modelVersion],
                [applicantId, jobId, cvId, 3, cvHash, "v1:required-skills-v1"],
            );
            return preview;
        },
    };
    return {
        service: new ApplicationEventMatchingService(db, inputs, matching, results),
        inserted,
        get scoreCalls() { return scoreCalls; },
    };
}

test("application reuses a scored preview without calling AI", async () => {
    const preview = MatchResult.createPreview({
        id: "123e4567-e89b-42d3-a456-426614174006",
        candidateId: applicantId, cvId, jobId, jobVersion: 3, cvHash, modelVersion: "v1:required-skills-v1",
    });
    preview.markScored(details);
    const context = setup(preview);

    assert.equal(await context.service.process(event), "processed");
    assert.equal(context.scoreCalls, 0);
    assert.equal(context.inserted.length, 2);
    const applicationResult = context.inserted[1];
    assert.match(applicationResult.sql, /INSERT INTO matching\.match_results/);
    assert.ok(applicationResult.values.includes(applicationId));
    assert.ok(applicationResult.values.includes(cvHash));
    assert.ok(applicationResult.values.includes(JSON.stringify(details)));
});

test("application calls AI when no scored preview is available", async () => {
    for (const preview of [null, MatchResult.createPreview({
        id: "123e4567-e89b-42d3-a456-426614174007",
        candidateId: applicantId, cvId, jobId, jobVersion: 3, cvHash, modelVersion: "v1:required-skills-v1",
    })]) {
        const context = setup(preview);
        assert.equal(await context.service.process(event), "processed");
        assert.equal(context.scoreCalls, 1);
        assert.equal(context.inserted.length, 2);
    }
});
