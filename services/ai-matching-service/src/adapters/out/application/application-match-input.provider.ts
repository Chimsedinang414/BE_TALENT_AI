import { Injectable } from "@nestjs/common";
import type { MatchResult } from "../../../core/domain/match-result.js";
import type { MatchInput, MatchInputProvider } from "../../../core/ports/match-input.provider.js";
import { ApplicationMatchingGrpcClient } from "./application-matching.grpc-client.js";
import { JobPostingGrpcClient } from "../job/job-posting.grpc-client.js";

const MAXIMUM_CV_SIZE = 5 * 1024 * 1024;

@Injectable()
export class ApplicationMatchInputProvider implements MatchInputProvider {
    constructor(
        private readonly applicationClient: ApplicationMatchingGrpcClient,
        private readonly jobPostingClient: JobPostingGrpcClient,
    ) {}

    async getInput(matchResult: MatchResult): Promise<MatchInput> {
        if (matchResult.type !== "APPLICATION" || !matchResult.applicationId) {
            throw new Error("An application result is required");
        }

        const prepared = await this.getApplicationInput(matchResult.applicationId, matchResult.jobId);
        if (prepared.cvId !== matchResult.cvId) throw new Error("Application CV does not match the requested result");
        return prepared.input;
    }

    async getApplicationInput(applicationId: string, jobId: string): Promise<{ input: MatchInput; cvId: string; applicantId: string }> {
        const applicationInput = await this.applicationClient.getApplicationMatchInput(applicationId);
        if (applicationInput.application_id !== applicationId ||
            applicationInput.job_id !== jobId) {
            throw new Error("Application input does not match the requested result");
        }
        if (!applicationInput.resume_file_name?.trim() ||
            !applicationInput.resume_content_type?.trim()) {
            throw new Error("Application CV file metadata is missing");
        }

        const currentJob = await this.jobPostingClient.getCurrentJob(jobId);

        const downloadUrl = new URL(applicationInput.resume_download_url);
        if (downloadUrl.protocol !== "https:" ||
            !["api.cloudinary.com", "res.cloudinary.com"].includes(downloadUrl.hostname)) {
            throw new Error("Application CV download URL is not trusted");
        }
        if (Date.parse(applicationInput.resume_url_expires_at) <= Date.now() ||
            !Number.isFinite(Date.parse(applicationInput.resume_url_expires_at))) {
            throw new Error("Application CV download URL has expired");
        }

        const response = await fetch(downloadUrl, {
            signal: AbortSignal.timeout(10000),
            redirect: "error",
        });
        if (!response.ok || !response.body) {
            throw new Error("Unable to download the application CV");
        }

        const chunks: Uint8Array[] = [];
        let totalBytes = 0;
        for await (const chunk of response.body) {
            totalBytes += chunk.length;
            if (totalBytes > MAXIMUM_CV_SIZE) {
                throw new Error("Application CV exceeds the size limit");
            }
            chunks.push(chunk);
        }
        if (totalBytes === 0) throw new Error("Application CV is empty");

        const cvDocument = new Uint8Array(totalBytes);
        let offset = 0;
        for (const chunk of chunks) {
            cvDocument.set(chunk, offset);
            offset += chunk.length;
        }

        return {
            cvId: applicationInput.resume_id,
            applicantId: applicationInput.applicant_id,
            input: {
                cvDocument,
                cvFileName: applicationInput.resume_file_name,
                cvContentType: applicationInput.resume_content_type,
                jobDescription: currentJob.jobDescription,
                jobVersion: currentJob.version,
            },
        };
    }
}
