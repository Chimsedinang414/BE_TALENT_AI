import { Injectable } from "@nestjs/common";
import { PrismaClientProvider } from "../../adapters/out/persistence/prisma-client.provider.js";
import { RecruiterAccessClient } from "../../adapters/out/application/recruiter-access.client.js";
import { SubscriptionAccessClient } from "../../adapters/out/subscription/subscription-access.client.js";

export interface ApplicationResult {
    applicationId: string;
    jobId: string;
    status: "SCORED" | "NOT_SCORED";
    score: number | null;
    details: unknown | null;
    scoredAt: Date | null;
}

@Injectable()
export class RecruiterResultsService {
    constructor(private readonly db: PrismaClientProvider, private readonly access: RecruiterAccessClient,
        private readonly subscriptions: SubscriptionAccessClient) {}

    async one(applicationId: string, bearer: string): Promise<ApplicationResult> {
        const jobId = await this.access.applicationJob(applicationId, bearer);
        await this.access.requireJobAccess(jobId, bearer);
        await this.subscriptions.requireAiMatching(bearer);
        const result = await this.latestForJob(jobId, [applicationId]);
        return result.get(applicationId) ?? this.notScored(applicationId, jobId);
    }

    async batch(jobId: string, applicationIds: string[], bearer: string): Promise<ApplicationResult[]> {
        await this.access.requireJobAccess(jobId, bearer);
        await this.subscriptions.requireAiMatching(bearer);
        const results = await this.latestForJob(jobId, applicationIds);
        return applicationIds.map(id => results.get(id) ?? this.notScored(id, jobId));
    }

    async rankings(jobId: string, page: number, size: number, bearer: string) {
        await this.access.requireJobAccess(jobId, bearer);
        await this.subscriptions.requireAiMatching(bearer);
        const rows = await this.db.$queryRaw<Array<{
            application_id: string; score: unknown; scored_at: Date; rank: bigint; total: bigint;
        }>>`
            WITH latest AS (
                SELECT DISTINCT ON (application_id) application_id, score, scored_at
                FROM matching.match_results
                WHERE type = 'APPLICATION' AND status = 'SCORED'
                  AND job_id = CAST(${jobId} AS uuid)
                ORDER BY application_id, scored_at DESC, id DESC
            ), ranked AS (
                SELECT application_id, score, scored_at,
                       row_number() OVER (ORDER BY score DESC, application_id) AS rank,
                       count(*) OVER () AS total
                FROM latest
            )
            SELECT application_id, score, scored_at, rank, total
            FROM ranked ORDER BY rank LIMIT ${size} OFFSET ${page * size}`;
        const total = rows.length ? Number(rows[0].total) : Number((await this.db.$queryRaw<Array<{ total: bigint }>>`
            SELECT count(DISTINCT application_id) AS total FROM matching.match_results
            WHERE type = 'APPLICATION' AND status = 'SCORED' AND job_id = CAST(${jobId} AS uuid)`)[0].total);
        return { jobId, page, size, total, items: rows.map(row => ({
            rank: Number(row.rank),
            applicationId: row.application_id, score: Number(row.score), scoredAt: row.scored_at,
        })) };
    }

    private async latestForJob(jobId: string, ids: string[]): Promise<Map<string, ApplicationResult>> {
        if (ids.length === 0) return new Map();
        const rows = await this.db.match_results.findMany({
            where: { type: "APPLICATION", status: "SCORED", job_id: jobId, application_id: { in: ids } },
            orderBy: [{ scored_at: "desc" }, { id: "desc" }],
        });
        const results = new Map<string, ApplicationResult>();
        for (const row of rows) {
            if (row.application_id && !results.has(row.application_id)) {
                results.set(row.application_id, {
                    applicationId: row.application_id, jobId, status: "SCORED",
                    score: row.score === null ? null : Number(row.score),
                    details: row.details, scoredAt: row.scored_at,
                });
            }
        }
        return results;
    }

    private notScored(applicationId: string, jobId: string): ApplicationResult {
        return { applicationId, jobId, status: "NOT_SCORED", score: null, details: null, scoredAt: null };
    }
}
