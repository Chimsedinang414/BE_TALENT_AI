import { Module } from "@nestjs/common";
import { HealthController } from "./health.controller.js";
import { PrismaClientProvider } from "./adapters/out/persistence/prisma-client.provider.js";
import { PrismaMatchResultRepository } from "./adapters/out/persistence/prisma-match-result.repository.js";
import { ApplicationMatchingGrpcClient } from "./adapters/out/application/application-matching.grpc-client.js";
import { ApplicationMatchInputProvider } from "./adapters/out/application/application-match-input.provider.js";

@Module({
    controllers: [HealthController],
    providers: [PrismaClientProvider, PrismaMatchResultRepository, ApplicationMatchingGrpcClient, ApplicationMatchInputProvider],
    exports: [PrismaMatchResultRepository, ApplicationMatchInputProvider],
})
export class MatchingModule {}
