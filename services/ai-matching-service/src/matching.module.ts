import { Module } from "@nestjs/common";
import { HealthController } from "./health.controller.js";
import { PrismaClientProvider } from "./adapters/out/persistence/prisma-client.provider.js";
import { PrismaMatchResultRepository } from "./adapters/out/persistence/prisma-match-result.repository.js";
import { ApplicationMatchingGrpcClient } from "./adapters/out/application/application-matching.grpc-client.js";
import { ApplicationMatchInputProvider } from "./adapters/out/application/application-match-input.provider.js";
import { JobPostingGrpcClient } from "./adapters/out/job/job-posting.grpc-client.js";
import { CandidateResumeClient } from "./adapters/out/profile/candidate-resume.client.js";
import { AiServerScorer } from "./adapters/out/ai/ai-server.scorer.js";
import { CandidatePreviewService } from "./core/application/candidate-preview.service.js";
import { PreviewController } from "./adapters/in/rest/preview.controller.js";
import { PreviewOpenApiController } from "./adapters/in/rest/preview-openapi.controller.js";
import { CANDIDATE_RESUME_PROVIDER, CURRENT_JOB_PROVIDER, MATCH_RESULT_REPOSITORY, MATCH_SCORER } from "./core/ports/tokens.js";

@Module({
    controllers: [HealthController, PreviewController, PreviewOpenApiController],
    providers: [
        PrismaClientProvider, PrismaMatchResultRepository, ApplicationMatchingGrpcClient,
        JobPostingGrpcClient, ApplicationMatchInputProvider, CandidateResumeClient,
        AiServerScorer, CandidatePreviewService,
        { provide: MATCH_RESULT_REPOSITORY, useExisting: PrismaMatchResultRepository },
        { provide: CANDIDATE_RESUME_PROVIDER, useExisting: CandidateResumeClient },
        { provide: CURRENT_JOB_PROVIDER, useExisting: JobPostingGrpcClient },
        { provide: MATCH_SCORER, useExisting: AiServerScorer },
    ],
    exports: [PrismaMatchResultRepository, JobPostingGrpcClient, ApplicationMatchInputProvider],
})
export class MatchingModule {}
