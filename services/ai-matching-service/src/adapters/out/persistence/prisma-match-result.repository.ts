import { Injectable } from "@nestjs/common";
import {
    MatchResult,
    type MatchResultProps,
} from "../../../core/domain/match-result.js";
import type { MatchDetails } from "../../../core/domain/match-details.js";
import type { MatchResultRepository } from "../../../core/ports/match-result.repository.js";
import {
    Prisma,
    type match_results,
} from "../../../generated/prisma/client.js";
import { PrismaClientProvider } from "./prisma-client.provider.js";

@Injectable()
export class PrismaMatchResultRepository implements MatchResultRepository {
    constructor(private readonly prismaClient: PrismaClientProvider) {}

    async save(result: MatchResult): Promise<void> {
        const values = result.toProps();
        const details =
            values.details === undefined
                ? Prisma.DbNull
                : (values.details as unknown as Prisma.InputJsonValue);

        await this.prismaClient.match_results.upsert({
            where: { id: values.id },
            create: {
                id: values.id,
                type: values.type,
                status: values.status,
                candidate_id: values.candidateId ?? null,
                cv_id: values.cvId,
                job_id: values.jobId,
                application_id: values.applicationId ?? null,
                job_version: values.jobVersion,
                cv_hash: values.cvHash,
                model_version: values.modelVersion,
                score: values.details?.score ?? null,
                details,
                error_code: values.errorCode ?? null,
                attempt_count: values.attemptCount,
                created_at: values.createdAt,
                updated_at: values.updatedAt,
                scored_at: values.scoredAt ?? null,
            },
            update: {
                status: values.status,
                score: values.details?.score ?? null,
                details,
                error_code: values.errorCode ?? null,
                attempt_count: values.attemptCount,
                updated_at: values.updatedAt,
                scored_at: values.scoredAt ?? null,
            },
        });
    }

    async findById(id: string): Promise<MatchResult | null> {
        const row = await this.prismaClient.match_results.findUnique({
            where: { id },
        });
        return row === null ? null : this.toDomain(row);
    }

    async findByApplicationId(
        applicationId: string,
    ): Promise<MatchResult | null> {
        const row = await this.prismaClient.match_results.findFirst({
            where: { type: "APPLICATION", application_id: applicationId },
            orderBy: [{ created_at: "desc" }, { id: "desc" }],
        });
        return row === null ? null : this.toDomain(row);
    }

    async findPreviewByInput(
        candidateId: string,
        jobId: string,
        cvId: string,
        jobVersion: number,
        cvHash: string,
        modelVersion: string,
    ): Promise<MatchResult | null> {
        const row = await this.prismaClient.match_results.findFirst({
            where: {
                type: "PREVIEW",
                status: { not: "FAILED" },
                candidate_id: candidateId,
                job_id: jobId,
                cv_id: cvId,
                job_version: jobVersion,
                cv_hash: cvHash,
                model_version: modelVersion,
            },
            orderBy: [{ created_at: "desc" }, { id: "desc" }],
        });
        return row === null ? null : this.toDomain(row);
    }

    private toDomain(row: match_results): MatchResult {
        const values: MatchResultProps = {
            id: row.id,
            type: row.type as MatchResultProps["type"],
            status: row.status as MatchResultProps["status"],
            candidateId: row.candidate_id ?? undefined,
            cvId: row.cv_id,
            jobId: row.job_id,
            applicationId: row.application_id ?? undefined,
            jobVersion: row.job_version,
            cvHash: row.cv_hash,
            modelVersion: row.model_version,
            details:
                row.details === null
                    ? undefined
                    : (row.details as unknown as MatchDetails),
            errorCode: row.error_code ?? undefined,
            attemptCount: row.attempt_count,
            createdAt: row.created_at,
            updatedAt: row.updated_at,
            scoredAt: row.scored_at ?? undefined,
        };
        return MatchResult.restore(values);
    }
}
