import assert from "node:assert/strict";
import { resolve } from "node:path";
import { test } from "node:test";
import { loadPackageDefinition, Server, ServerCredentials } from "@grpc/grpc-js";
import { loadSync } from "@grpc/proto-loader";
import { JobPostingGrpcClient } from "../dist/adapters/out/job/job-posting.grpc-client.js";
import { ApplicationMatchInputProvider } from "../dist/adapters/out/application/application-match-input.provider.js";
import { MatchResult } from "../dist/core/domain/match-result.js";

test("gets the current job and its version over gRPC", async () => {
    const jobId = "123e4567-e89b-42d3-a456-426614174000";
    const serviceToken = "job-grpc-test-token-at-least-32-characters";
    let currentVersion = 7;
    const protoPath = resolve("../../shared/proto/job_service.proto");
    const definition = loadPackageDefinition(loadSync(protoPath, { keepCase: true }));
    const jobService = definition.searchjob.job.v1.JobService;
    const server = new Server();
    server.addService(jobService.service, {
        GetJobSnapshot(call, callback) {
            assert.equal(call.metadata.get("authorization")[0], `Bearer ${serviceToken}`);
            callback(null, {
                job_id: call.request.job_id,
                title: "Frontend Developer",
                description: "Xây dựng giao diện web",
                requirements: "Biết React",
                required_skills: ["React", "TypeScript"],
                location: "Hồ Chí Minh",
                version: currentVersion,
            });
        },
    });

    const port = await new Promise((resolvePort, rejectPort) => {
        server.bindAsync("127.0.0.1:0", ServerCredentials.createInsecure(),
            (error, boundPort) => error ? rejectPort(error) : resolvePort(boundPort));
    });
    process.env.JOBS_GRPC_SERVICE_TOKEN = serviceToken;
    process.env.JOB_GRPC_HOST = "127.0.0.1";
    process.env.JOB_GRPC_PORT = String(port);
    process.env.JOB_GRPC_ALLOW_PLAINTEXT = "true";
    process.env.JOB_GRPC_PROTO_PATH = protoPath;

    const client = new JobPostingGrpcClient();
    try {
        const job = await client.getCurrentJob(jobId);
        assert.equal(job.jobId, jobId);
        assert.equal(job.version, 7);
        assert.match(job.jobDescription, /Xây dựng giao diện web/);
        assert.match(job.jobDescription, /Biết React/);
        assert.match(job.jobDescription, /^Kỹ năng bắt buộc: React, TypeScript$/m);
        currentVersion = 0;
        const initialJob = await client.getCurrentJob(jobId);
        assert.equal(initialJob.version, 0);
    } finally {
        client.onModuleDestroy();
        await new Promise((resolveShutdown) => server.tryShutdown(resolveShutdown));
    }
});

test("uses the current job instead of the application job snapshot", async () => {
    const applicationId = "123e4567-e89b-42d3-a456-426614174001";
    const jobId = "123e4567-e89b-42d3-a456-426614174002";
    const cvId = "123e4567-e89b-42d3-a456-426614174003";
    const result = MatchResult.createForApplication({
        id: "123e4567-e89b-42d3-a456-426614174004",
        applicationId, jobId, cvId,
        jobVersion: 7, cvHash: "cv-hash", modelVersion: "model-1",
    });
    const applicationClient = {
        async getApplicationMatchInput() {
            return {
                application_id: applicationId, job_id: jobId, resume_id: cvId,
                job_snapshot_json: '{"title":"Old job"}',
                resume_file_name: "candidate.pdf",
                resume_content_type: "application/pdf",
                resume_download_url: "https://res.cloudinary.com/demo/candidate.pdf",
                resume_url_expires_at: new Date(Date.now() + 300000).toISOString(),
            };
        },
    };
    const jobClient = {
        async getCurrentJob() {
            return { jobId, version: 7, jobDescription: "Current job requirements" };
        },
    };
    const originalFetch = globalThis.fetch;
    globalThis.fetch = async () => new Response(new Uint8Array([1, 2, 3]));
    try {
        const provider = new ApplicationMatchInputProvider(applicationClient, jobClient);
        const input = await provider.getInput(result);
        assert.equal(input.jobDescription, "Current job requirements");
        assert.equal(input.jobVersion, 7);
        assert.equal(input.cvFileName, "candidate.pdf");
        assert.equal(input.cvContentType, "application/pdf");
    } finally {
        globalThis.fetch = originalFetch;
    }
});
