import { Injectable, type OnModuleDestroy } from "@nestjs/common";
import { config } from "dotenv";
import { Client, credentials, loadPackageDefinition, Metadata, type ServiceClientConstructor } from "@grpc/grpc-js";
import { loadSync } from "@grpc/proto-loader";
import { resolve } from "node:path";

export interface ApplicationMatchInput {
    application_id: string;
    job_id: string;
    applicant_id: string;
    resume_id: string;
    resume_version: number;
    job_snapshot_json: string;
    applicant_snapshot_json: string;
    resume_download_url: string;
    resume_url_expires_at: string;
    resume_file_name: string;
    resume_content_type: string;
}

interface ApplicationMatchingClient extends Client {
    GetApplicationMatchInput(
        request: { application_id: string },
        metadata: Metadata,
        options: { deadline: Date },
        callback: (error: Error | null, response: ApplicationMatchInput) => void,
    ): void;
}

@Injectable()
export class ApplicationMatchingGrpcClient implements OnModuleDestroy {
    private readonly client: ApplicationMatchingClient;
    private readonly serviceToken: string;

    constructor() {
        config({ path: resolve(process.cwd(), "../../.env") });
        this.serviceToken = process.env.MATCHING_SERVICE_TOKEN ?? "";
        if (this.serviceToken.length < 32) throw new Error("MATCHING_SERVICE_TOKEN is required");

        const protoPath = process.env.APP_MATCHING_PROTO_PATH
            ?? resolve(process.cwd(), "../../shared/proto/application_matching.proto");
        const definition = loadPackageDefinition(loadSync(protoPath, { keepCase: true }));
        const packageDefinition = definition.searchjob as Record<string, unknown>;
        const applicationPackage = packageDefinition.application as Record<string, unknown>;
        const matchingPackage = applicationPackage.matching as Record<string, unknown>;
        const versionPackage = matchingPackage.v1 as Record<string, unknown>;
        const Service = versionPackage.ApplicationMatchingService as ServiceClientConstructor;

        const host = process.env.APP_MATCHING_GRPC_HOST ?? "localhost";
        const port = process.env.APP_MATCHING_GRPC_PORT ?? "50055";
        const transport = process.env.APP_MATCHING_GRPC_ALLOW_PLAINTEXT === "true"
            ? credentials.createInsecure() : credentials.createSsl();
        this.client = new Service(`${host}:${port}`, transport) as unknown as ApplicationMatchingClient;
    }

    getApplicationMatchInput(applicationId: string): Promise<ApplicationMatchInput> {
        const metadata = new Metadata();
        metadata.set("authorization", `Bearer ${this.serviceToken}`);
        return new Promise((resolveInput, rejectInput) => {
            this.client.GetApplicationMatchInput(
                { application_id: applicationId },
                metadata,
                { deadline: new Date(Date.now() + 5000) },
                (error, response) => error ? rejectInput(error) : resolveInput(response),
            );
        });
    }

    onModuleDestroy(): void {
        this.client.close();
    }
}
