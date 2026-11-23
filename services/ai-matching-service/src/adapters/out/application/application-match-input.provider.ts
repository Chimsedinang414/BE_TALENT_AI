import { Injectable } from "@nestjs/common";
import type { MatchResult } from "../../../core/domain/match-result.js";
import type { MatchInput, MatchInputProvider } from "../../../core/ports/match-input.provider.js";
import { ApplicationMatchingGrpcClient } from "./application-matching.grpc-client.js";

const MAXIMUM_CV_SIZE = 5 * 1024 * 1024;

@Injectable()
export class ApplicationMatchInputProvider implements MatchInputProvider {
    constructor(private readonly applicationClient: ApplicationMatchingGrpcClient) {}

    async getInput(matchResult: MatchResult): Promise<MatchInput> {
        if (matchResult.type !== "APPLICATION" || !matchResult.applicationId) {
            throw new Error("An application result is required");
        }

        const applicationInput = await this.applicationClient.getApplicationMatchInput(matchResult.applicationId);
        if (applicationInput.application_id !== matchResult.applicationId ||
            applicationInput.job_id !== matchResult.jobId ||
            applicationInput.resume_id !== matchResult.cvId) {
            throw new Error("Application input does not match the requested result");
        }
        if (!applicationInput.resume_file_name?.trim() ||
            !applicationInput.resume_content_type?.trim()) {
            throw new Error("Application CV file metadata is missing");
        }

        const jobSnapshot: unknown = JSON.parse(applicationInput.job_snapshot_json);
        if (!jobSnapshot || typeof jobSnapshot !== "object" || Array.isArray(jobSnapshot) ||
            typeof (jobSnapshot as Record<string, unknown>).title !== "string") {
            throw new Error("Application job snapshot is invalid");
        }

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
            cvDocument,
            cvFileName: applicationInput.resume_file_name,
            cvContentType: applicationInput.resume_content_type,
            jobDescription: JSON.stringify(jobSnapshot),
        };
    }
}
