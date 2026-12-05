import { BadGatewayException, BadRequestException, Injectable, NotFoundException, type OnModuleDestroy } from "@nestjs/common";
import { Client, credentials, loadPackageDefinition, Metadata, status, type ServiceClientConstructor } from "@grpc/grpc-js";
import { loadSync } from "@grpc/proto-loader";
import { config } from "dotenv";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import type { CurrentJob, CurrentJobProvider } from "../../../core/ports/current-job.provider.js";

interface JobSnapshotResponse {
    job_id: string;
    title: string;
    description: string;
    requirements: string;
    version: number;
    location: string;
    employment_type: string;
    experience_level: string;
    required_skills: string[];
}

interface JobServiceClient extends Client {
    GetJobSnapshot(
        request: { job_id: string },
        metadata: Metadata,
        options: { deadline: Date },
        callback: (error: Error | null, response: JobSnapshotResponse) => void,
    ): void;
}

@Injectable()
export class JobPostingGrpcClient implements CurrentJobProvider, OnModuleDestroy {
    private readonly client: JobServiceClient;
    private readonly serviceToken: string;

    constructor() {
        config({ path: resolve(process.cwd(), "../../.env") });
        this.serviceToken = process.env.JOBS_GRPC_SERVICE_TOKEN ?? "";
        if (this.serviceToken.length < 32) {
            throw new Error("JOBS_GRPC_SERVICE_TOKEN is required");
        }

        const protoPath = process.env.JOB_GRPC_PROTO_PATH
            ?? resolve(process.cwd(), "../../shared/proto/job_service.proto");
        const definition = loadPackageDefinition(loadSync(protoPath, {
            keepCase: true,
            longs: Number,
            defaults: true,
        }));
        const searchjobPackage = definition.searchjob as Record<string, unknown>;
        const jobPackage = searchjobPackage.job as Record<string, unknown>;
        const versionPackage = jobPackage.v1 as Record<string, unknown>;
        const Service = versionPackage.JobService as ServiceClientConstructor;

        const host = process.env.JOB_GRPC_HOST ?? "localhost";
        const port = process.env.JOB_GRPC_PORT ?? "50054";
        const certificatePath = process.env.JOB_GRPC_CA_CERTIFICATE;
        const transport = process.env.JOB_GRPC_ALLOW_PLAINTEXT === "true"
            ? credentials.createInsecure()
            : credentials.createSsl(certificatePath ? readFileSync(certificatePath) : undefined);
        this.client = new Service(`${host}:${port}`, transport) as unknown as JobServiceClient;
    }

    async getCurrentJob(jobId: string): Promise<CurrentJob> {
        const metadata = new Metadata();
        metadata.set("authorization", `Bearer ${this.serviceToken}`);
        let response: JobSnapshotResponse;
        try {
            response = await new Promise<JobSnapshotResponse>((resolveJob, rejectJob) => {
                this.client.GetJobSnapshot(
                    { job_id: jobId },
                    metadata,
                    { deadline: new Date(Date.now() + 5000) },
                    (error, job) => error ? rejectJob(error) : resolveJob(job),
                );
            });
        } catch (error) {
            const code = error && typeof error === "object" && "code" in error ? error.code : undefined;
            if (code === status.NOT_FOUND) throw new NotFoundException("Job not found");
            if (code === status.FAILED_PRECONDITION) throw new BadRequestException("Job is not published");
            throw new BadGatewayException("Job Posting Service is unavailable");
        }

        if (response.job_id !== jobId || !response.title?.trim() ||
            !response.description?.trim() || !response.requirements?.trim() ||
            !Number.isSafeInteger(response.version) || response.version < 0) {
            throw new Error("Job Posting returned an invalid current job");
        }

        const jobDescription = [
            `Vị trí: ${response.title}`,
            `Mô tả công việc: ${response.description}`,
            `Yêu cầu: ${response.requirements}`,
            response.required_skills?.length ? `Kỹ năng bắt buộc: ${response.required_skills.join(", ")}` : "",
            response.location ? `Địa điểm: ${response.location}` : "",
            response.employment_type ? `Hình thức: ${response.employment_type}` : "",
            response.experience_level ? `Cấp độ: ${response.experience_level}` : "",
        ].filter(Boolean).join("\n");

        return { jobId, version: response.version, jobDescription };
    }

    onModuleDestroy(): void {
        this.client.close();
    }
}
