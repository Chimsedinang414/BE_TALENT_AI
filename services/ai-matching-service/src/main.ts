import "reflect-metadata";
import { config } from "dotenv";
import { resolve } from "node:path";
import { NestFactory } from "@nestjs/core";
import { MatchingModule } from "./matching.module.js";

config({ path: resolve(process.cwd(), "../../.env") });

async function bootstrap() {
    const app = await NestFactory.create(MatchingModule);
    app.enableShutdownHooks();
    await app.listen(Number(process.env.PORT ?? 3006));
}

void bootstrap();
