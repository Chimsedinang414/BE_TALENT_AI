import { BadRequestException, Body, Controller, Get, Headers, HttpCode, Param, Post, Query } from "@nestjs/common";
import { RecruiterResultsService } from "../../../core/application/recruiter-results.service.js";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function requiredId(value: unknown, name: string): string {
    if (typeof value !== "string" || !uuid.test(value)) throw new BadRequestException(`${name} must be a UUID`);
    return value.toLowerCase();
}

@Controller("api/v1/matching")
export class RecruiterResultsController {
    constructor(private readonly results: RecruiterResultsService) {}

    @Post("applications/results\\:batch")
    @HttpCode(200)
    batch(@Body() body: unknown, @Headers("authorization") bearer: string) {
        if (!body || typeof body !== "object" || Array.isArray(body)) throw new BadRequestException("jobId and applicationIds are required");
        const request = body as Record<string, unknown>;
        const jobId = requiredId(request.jobId, "jobId");
        if (!Array.isArray(request.applicationIds) || request.applicationIds.length < 1 || request.applicationIds.length > 100)
            throw new BadRequestException("applicationIds must contain 1 to 100 IDs");
        const ids = request.applicationIds.map(id => requiredId(id, "applicationId"));
        if (new Set(ids).size !== ids.length) throw new BadRequestException("applicationIds must be unique");
        return this.results.batch(jobId, ids, bearer);
    }

    @Get("applications/:applicationId")
    one(@Param("applicationId") applicationId: string, @Headers("authorization") bearer: string) {
        return this.results.one(requiredId(applicationId, "applicationId"), bearer);
    }

    @Get("jobs/:jobId/rankings")
    rankings(@Param("jobId") jobId: string, @Query("page") rawPage: string | undefined,
        @Query("size") rawSize: string | undefined, @Headers("authorization") bearer: string) {
        const page = rawPage === undefined ? 0 : Number(rawPage);
        const size = rawSize === undefined ? 20 : Number(rawSize);
        if (!Number.isSafeInteger(page) || page < 0 || page > 10000 ||
            !Number.isSafeInteger(size) || size < 1 || size > 100)
            throw new BadRequestException("page must be 0..10000 and size must be 1..100");
        return this.results.rankings(requiredId(jobId, "jobId"), page, size, bearer);
    }
}
