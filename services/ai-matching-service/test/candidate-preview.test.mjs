import assert from "node:assert/strict";
import { test } from "node:test";
import { MatchResult } from "../dist/core/domain/match-result.js";
import { CandidatePreviewService } from "../dist/core/application/candidate-preview.service.js";
import { AiServerScorer } from "../dist/adapters/out/ai/ai-server.scorer.js";
import { CandidateResumeClient } from "../dist/adapters/out/profile/candidate-resume.client.js";
import { ScorerUnavailableError } from "../dist/core/ports/match-scorer.js";

const cvId = "123e4567-e89b-42d3-a456-426614174001";
const resumeVersionId = "123e4567-e89b-42d3-a456-426614174011";
const jobId = "123e4567-e89b-42d3-a456-426614174002";
const candidateId = "123e4567-e89b-42d3-a456-426614174003";
const details = {
    score: 75,
    semantic_score: 70,
    skill_score: 80,
    matched_skills: ["TypeScript"],
    missing_skills: ["React"],
    explanation: "Khớp phần lớn yêu cầu",
    field_scores: {},
};

test("preview reuses a score only while CV, job and model inputs match", async () => {
    const saved = [];
    let jobVersion = 3;
    let cvHash = "cv-hash";
    let scoreCalls = 0;
    const repository = {
        async save(result) {
            const index = saved.findIndex((item) => item.id === result.id);
            if (index < 0) saved.push(result);
            else saved[index] = result;
        },
        async findById(id) { return saved.find((item) => item.id === id) ?? null; },
        async findPreviewByInput(user, job, cv, version, hash, model) {
            return saved.find((item) => item.candidateId === user && item.jobId === job &&
                item.cvId === cv && item.jobVersion === version && item.cvHash === hash &&
                item.modelVersion === model && item.status !== "FAILED") ?? null;
        },
    };
    const resumes = {
        async getOwnedResume(id, bearer) {
            assert.ok(id === cvId || id === resumeVersionId);
            assert.equal(bearer, "Bearer candidate-token");
            return { id: resumeVersionId, cvId, userId: candidateId, fileName: "cv.pdf", contentType: "application/pdf" };
        },
        async download() { return { document: new Uint8Array([1, 2]), hash: cvHash }; },
    };
    const jobs = {
        async getCurrentJob() { return { jobId, version: jobVersion, jobDescription: "Current JD" }; },
    };
    const scorer = {
        async score() { scoreCalls++; return details; },
    };
    // A score from before explicit required skills must be recomputed.
    const legacy = MatchResult.createPreview({
        id: "123e4567-e89b-42d3-a456-426614174099",
        candidateId, cvId: resumeVersionId, jobId, jobVersion, cvHash,
        modelVersion: process.env.MATCHING_MODEL_VERSION ?? "v1",
    });
    legacy.markScored({ ...details, score: 100 });
    saved.push(legacy);
    const service = new CandidatePreviewService(repository, resumes, jobs, scorer);

    const first = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.equal(first.status, "SCORED");
    assert.equal(first.cvId, cvId);
    assert.equal(first.resumeVersionId, resumeVersionId);
    assert.equal(first.score, 75);
    assert.deepEqual(await service.create(cvId, jobId, "Bearer candidate-token"), first);
    assert.equal(scoreCalls, 1);
    assert.deepEqual(await service.get(first.matchId, "Bearer candidate-token"), first);

    jobVersion = 0;
    const initialVersion = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.equal(initialVersion.jobVersion, 0);
    assert.equal(initialVersion.status, "SCORED");

    jobVersion = 4;
    const updated = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.notEqual(updated.matchId, first.matchId);
    assert.equal(updated.jobVersion, 4);
    assert.equal(scoreCalls, 3);

    cvHash = "new-cv-hash";
    const changedCv = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.notEqual(changedCv.matchId, updated.matchId);
    assert.equal(scoreCalls, 4);

    jobVersion = 5;
    scorer.score = async () => { throw new ScorerUnavailableError(); };
    await assert.rejects(service.create(cvId, jobId, "Bearer candidate-token"), error => error.status === 503);
    const failed = saved.find(item => item.jobVersion === 5 && item.status === "FAILED");
    assert.ok(failed);
    assert.equal(failed.status, "FAILED");
    assert.equal(failed.errorCode, "AI_UNAVAILABLE");
    scorer.score = async () => { scoreCalls++; return details; };
    const retried = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.equal(retried.status, "SCORED");
    assert.notEqual(retried.matchId, failed.matchId);
});

test("AI scorer sends multipart data and omits AI summaries", async () => {
    process.env.AI_SERVER_URL = "http://localhost:8000/api/v1/match";
    process.env.AI_SERVER_TOKEN = "test-ai-token";
    const originalFetch = globalThis.fetch;
    globalThis.fetch = async (_url, options) => {
        assert.equal(options.headers.authorization, "Bearer test-ai-token");
        assert.equal(options.body.get("jd_text"), "Current JD");
        const file = options.body.get("cv");
        assert.equal(file.name, "cv.pdf");
        assert.equal(file.type, "application/pdf");
        return new Response(JSON.stringify({ ...details, cv_summary: { private: true } }), {
            headers: { "content-type": "application/json" },
        });
    };
    try {
        const scorer = new AiServerScorer();
        const result = await scorer.score({
            cvDocument: new Uint8Array([1, 2]), cvFileName: "cv.pdf",
            cvContentType: "application/pdf", jobDescription: "Current JD", jobVersion: 3,
        });
        assert.deepEqual(result, details);
        assert.equal("cv_summary" in result, false);
    } finally {
        globalThis.fetch = originalFetch;
    }
});

test("8.3.2 reconciles CV evidence with each JD requirement", async () => {
    const saved = [];
    const repository = {
        async save(result) { saved.push(result); },
        async findPreviewByInput() { return null; },
        async findById() { return null; },
    };
    const resumes = {
        async getOwnedResume() {
            return { id: resumeVersionId, cvId, userId: candidateId, fileName: "backend.pdf", contentType: "application/pdf" };
        },
        async download() {
            return { document: new Uint8Array([9, 8, 7]), hash: "cv-reconciliation-hash" };
        },
    };
    const jobs = {
        async getCurrentJob() {
            return {
                jobId,
                version: 7,
                jobDescription: "Yêu cầu Java, Spring Boot và PostgreSQL.",
            };
        },
    };
    const reconciliationDetails = {
        score: 88,
        semantic_score: 85,
        skill_score: 90,
        matched_skills: ["Java", "Spring Boot"],
        missing_skills: ["PostgreSQL"],
        explanation: "CV có Java và Spring Boot; chưa thấy bằng chứng PostgreSQL.",
        field_scores: {
            "Java": {
                score: 95,
                status: "matched",
                evidence: "5 năm kinh nghiệm phát triển Java.",
                requirement: "Java",
                reason: "CV có kinh nghiệm Java phù hợp yêu cầu.",
                model: "v1",
            },
            "PostgreSQL": {
                score: 20,
                status: "missing",
                evidence: "Không tìm thấy PostgreSQL trong CV.",
                requirement: "PostgreSQL",
                reason: "Yêu cầu chưa được chứng minh trong CV.",
                model: "v1",
            },
        },
    };
    const scorer = {
        async score(input) {
            assert.equal(input.jobDescription, "Yêu cầu Java, Spring Boot và PostgreSQL.");
            assert.deepEqual(input.cvDocument, new Uint8Array([9, 8, 7]));
            return reconciliationDetails;
        },
    };
    const service = new CandidatePreviewService(repository, resumes, jobs, scorer);

    const result = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.deepEqual(result.matched_skills, ["Java", "Spring Boot"]);
    assert.deepEqual(result.missing_skills, ["PostgreSQL"]);
    assert.equal(result.field_scores["Java"].requirement, "Java");
    assert.match(result.field_scores["Java"].evidence, /Java/);
    assert.equal(result.field_scores["PostgreSQL"].status, "missing");
    assert.equal(saved.length, 1);
});

test("8.3.3 returns a bounded score and JD-based explanation", async () => {
    const repository = {
        async save() {},
        async findPreviewByInput() { return null; },
        async findById() { return null; },
    };
    const resumes = {
        async getOwnedResume() {
            return { id: resumeVersionId, cvId, userId: candidateId, fileName: "cv.pdf", contentType: "application/pdf" };
        },
        async download() {
            return { document: new Uint8Array([1]), hash: "cv-score-hash" };
        },
    };
    const jobs = {
        async getCurrentJob() {
            return { jobId, version: 2, jobDescription: "Backend Developer cần TypeScript và React." };
        },
    };
    const scorer = {
        async score() {
            return {
                score: 82.345,
                semantic_score: 80,
                skill_score: 85,
                matched_skills: ["TypeScript"],
                missing_skills: ["React"],
                explanation: "CV đáp ứng yêu cầu TypeScript nhưng thiếu bằng chứng React.",
                field_scores: {},
            };
        },
    };
    const service = new CandidatePreviewService(repository, resumes, jobs, scorer);

    const result = await service.create(cvId, jobId, "Bearer candidate-token");
    assert.equal(result.status, "SCORED");
    assert.equal(result.score, 82.35);
    assert.equal(result.semantic_score, 80);
    assert.equal(result.skill_score, 85);
    assert.match(result.explanation, /React/);
    assert.deepEqual(result.matched_skills, ["TypeScript"]);
    assert.deepEqual(result.missing_skills, ["React"]);
});

test("preview CV lookup uses the candidate-only Profile endpoint", async () => {
    const originalFetch = globalThis.fetch;
    globalThis.fetch = async (url, options) => {
        assert.equal(url.pathname, "/api/v1/cvs");
        assert.equal(options.headers.authorization, "Bearer candidate-token");
        return new Response(JSON.stringify({ data: [{
            id: cvId, cvId: "5c9d94c4-4711-4a64-b356-82c3f23c1a97", userId: candidateId,
            fileUrl: "https://res.cloudinary.com/demo/cv.pdf",
            fileName: "cv.pdf", contentType: "application/pdf",
        }] }), { headers: { "content-type": "application/json" } });
    };
    try {
        const profile = new CandidateResumeClient();
        const resume = await profile.getOwnedResume(cvId, "Bearer candidate-token");
        assert.equal(resume.userId, candidateId);
        const byRootId = await profile.getOwnedResume("5c9d94c4-4711-4a64-b356-82c3f23c1a97", "Bearer candidate-token");
        assert.equal(byRootId.id, cvId);
    } finally {
        globalThis.fetch = originalFetch;
    }
});
