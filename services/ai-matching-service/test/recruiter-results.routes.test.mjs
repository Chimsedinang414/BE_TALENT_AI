import assert from "node:assert/strict";
import { test } from "node:test";
import "reflect-metadata";
import { Module } from "@nestjs/common";
import { NestFactory } from "@nestjs/core";
import { RecruiterResultsController } from "../dist/adapters/in/rest/recruiter-results.controller.js";
import { RecruiterResultsService } from "../dist/core/application/recruiter-results.service.js";

const jobId = "123e4567-e89b-42d3-a456-426614174002";
const applicationId = "123e4567-e89b-42d3-a456-426614174003";

test("recruiter endpoints route to the intended handler and validate inputs", async () => {
    const calls = [];
    const service = {
        one: async (...args) => { calls.push("one"); return { applicationId: args[0] }; },
        batch: async (...args) => { calls.push("batch"); return args[1]; },
        rankings: async (...args) => { calls.push("rankings"); return { jobId: args[0], page: args[1], size: args[2] }; },
    };
    class TestModule {}
    Module({ controllers: [RecruiterResultsController], providers: [
        { provide: RecruiterResultsService, useValue: service },
    ] })(TestModule);
    const app = await NestFactory.create(TestModule, { logger: false });
    await app.listen(0, "127.0.0.1");
    try {
        const base = await app.getUrl();
        const headers = { authorization: "Bearer recruiter-token" };
        const one = await fetch(`${base}/api/v1/matching/applications/${applicationId}`, { headers });
        assert.equal(one.status, 200);
        assert.equal((await one.json()).applicationId, applicationId);

        const batch = await fetch(`${base}/api/v1/matching/applications/results:batch`, {
            method: "POST", headers: { ...headers, "content-type": "application/json" },
            body: JSON.stringify({ jobId, applicationIds: [applicationId] }),
        });
        assert.equal(batch.status, 200);
        assert.deepEqual(await batch.json(), [applicationId]);

        const ranking = await fetch(`${base}/api/v1/matching/jobs/${jobId}/rankings?page=2&size=10`, { headers });
        assert.equal(ranking.status, 200);
        assert.deepEqual(await ranking.json(), { jobId, page: 2, size: 10 });
        assert.deepEqual(calls, ["one", "batch", "rankings"]);
    } finally { await app.close(); }
});
