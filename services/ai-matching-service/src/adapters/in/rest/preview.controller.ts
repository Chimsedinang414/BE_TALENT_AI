import {
    BadRequestException,
    Body,
    Controller,
    Get,
    Headers,
    HttpCode,
    Param,
    Post,
} from "@nestjs/common";
import { CandidatePreviewService } from "../../../core/application/candidate-preview.service.js";

@Controller("api/v1/matching/previews")
export class PreviewController {
    constructor(private readonly previews: CandidatePreviewService) {}

    @Post()
    @HttpCode(200)
    create(@Body() body: unknown, @Headers("authorization") bearer: string) {
        if (!body || typeof body !== "object" || Array.isArray(body)) {
            throw new BadRequestException("cvId and jobId are required");
        }
        const request = body as Record<string, unknown>;
        if (
            typeof request.cvId !== "string" ||
            typeof request.jobId !== "string"
        ) {
            throw new BadRequestException("cvId and jobId are required");
        }
        return this.previews.create(request.cvId, request.jobId, bearer);
    }

    @Get(":matchId")
    get(
        @Param("matchId") matchId: string,
        @Headers("authorization") bearer: string,
    ) {
        return this.previews.get(matchId, bearer);
    }
}
