import { Injectable, type OnModuleDestroy, type OnModuleInit } from "@nestjs/common";
import { PrismaPg } from "@prisma/adapter-pg";
import { config } from "dotenv";
import { resolve } from "node:path";
import { createMatchingDatabaseUrl } from "../../../config/matching-database-url.js";
import { PrismaClient } from "../../../generated/prisma/client.js";

@Injectable()
export class PrismaClientProvider extends PrismaClient implements OnModuleInit, OnModuleDestroy {
    constructor() {
        // Local development reads the repository .env. Docker supplies the same variables directly.
        config({ path: resolve(process.cwd(), "../../.env") });
        const connectionString = createMatchingDatabaseUrl(process.env);
        super({ adapter: new PrismaPg({ connectionString }) });
    }

    async onModuleInit(): Promise<void> {
        await this.$connect();
    }

    async onModuleDestroy(): Promise<void> {
        await this.$disconnect();
    }
}
