import "reflect-metadata";
import { NestFactory } from "@nestjs/core";
import { MatchingModule } from "./matching.module.js";

async function bootstrap() {
    const app = await NestFactory.create(MatchingModule);
    app.enableShutdownHooks();
    await app.listen(Number(process.env.PORT ?? 3006));
}

void bootstrap();
