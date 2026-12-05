import { Injectable, Logger } from "@nestjs/common";
import { createHash, randomUUID } from "node:crypto";
import { getMatchingModelVersion } from "../../config/matching-model-version.js";
import { ApplicationMatchInputProvider } from "../../adapters/out/application/application-match-input.provider.js";
import { PrismaClientProvider } from "../../adapters/out/persistence/prisma-client.provider.js";
import { PrismaMatchResultRepository } from "../../adapters/out/persistence/prisma-match-result.repository.js";
import { MatchingScoringService } from "./matching-scoring.service.js";

export interface ApplicationCreatedEvent {
    event_id: string;
    event_type: "application.created";
    payload: { application_id: string; job_id: string; applicant_id: string };
}

@Injectable()
export class ApplicationEventMatchingService {
    private readonly log = new Logger(ApplicationEventMatchingService.name);
    constructor(
        private readonly db: PrismaClientProvider,
        private readonly inputs: ApplicationMatchInputProvider,
        private readonly matching: MatchingScoringService,
        private readonly results: PrismaMatchResultRepository,
    ) {}

    async alreadyProcessed(eventId: string): Promise<boolean> {
        const rows = await this.db.$queryRaw<Array<{ event_id: string }>>`
            SELECT event_id FROM matching.processed_events WHERE event_id = CAST(${eventId} AS uuid)`;
        return rows.length > 0;
    }

    async process(event: ApplicationCreatedEvent): Promise<"processed" | "duplicate"> {
        if (await this.alreadyProcessed(event.event_id)) return "duplicate";
        const { application_id: applicationId, job_id: jobId, applicant_id: applicantId } = event.payload;
        const prepared = await this.inputs.getApplicationInput(applicationId, jobId);
        if (prepared.applicantId !== applicantId) throw new Error("Application applicant ID differs from event");
        const cvHash = createHash("sha256").update(prepared.input.cvDocument).digest("hex");
        const modelVersion = getMatchingModelVersion();
        const preview = await this.results.findPreviewByInput(
            applicantId, jobId, prepared.cvId, prepared.input.jobVersion, cvHash, modelVersion,
        );
        const reusedDetails = preview?.status === "SCORED" ? preview.details : undefined;
        const details = reusedDetails ?? await this.matching.score(prepared.input);
        const resultId = randomUUID();
        const committed = await this.db.$transaction(async tx => {
            const inserted = await tx.$executeRaw`
                INSERT INTO matching.processed_events(event_id, event_type)
                VALUES (CAST(${event.event_id} AS uuid), ${event.event_type})
                ON CONFLICT (event_id) DO NOTHING`;
            if (inserted === 0) return false;
            await tx.$executeRaw`
                INSERT INTO matching.match_results
                    (id,type,status,candidate_id,cv_id,job_id,application_id,job_version,
                     cv_hash,model_version,score,details,attempt_count,scored_at)
                VALUES (CAST(${resultId} AS uuid),'APPLICATION','SCORED',
                    CAST(${applicantId} AS uuid),CAST(${prepared.cvId} AS uuid),CAST(${jobId} AS uuid),
                    CAST(${applicationId} AS uuid),${prepared.input.jobVersion},${cvHash},${modelVersion},
                    CAST(${details.score} AS numeric),CAST(${JSON.stringify(details)} AS jsonb),1,now())`;
            return true;
        });
        if (committed)
            this.log.log(
                `stage=result_persisted event_id=${event.event_id} application_id=${applicationId} result_id=${resultId} source=${reusedDetails ? "preview" : "ai"}`,
            );
        return committed ? "processed" : "duplicate";
    }
}
