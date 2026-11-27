import { BadGatewayException, ForbiddenException, Injectable, UnauthorizedException } from "@nestjs/common";

@Injectable()
export class RecruiterAccessClient {
    private readonly baseUrl = process.env.APPLICATION_SERVICE_URL
        ?? `http://${process.env.APP_MATCHING_GRPC_HOST ?? "localhost"}:3005`;

    async applicationJob(applicationId: string, bearer: string): Promise<string> {
        const body = await this.get(`/api/v1/applications/${applicationId}`, bearer);
        const data = body && typeof body === "object" && "data" in body ? body.data : null;
        const jobId = data && typeof data === "object" && "jobId" in data ? data.jobId : null;
        if (typeof jobId !== "string") throw new BadGatewayException("Application Service returned invalid application data");
        return jobId;
    }

    async requireJobAccess(jobId: string, bearer: string): Promise<void> {
        await this.get(`/api/v1/recruiter/jobs/${jobId}/applications?page=0&size=1`, bearer);
    }

    private async get(path: string, bearer: string): Promise<unknown> {
        if (!bearer?.startsWith("Bearer ")) throw new UnauthorizedException();
        let response: Response;
        try {
            response = await fetch(new URL(path, this.baseUrl), {
                headers: { authorization: bearer },
                signal: AbortSignal.timeout(5000),
            });
        } catch {
            throw new BadGatewayException("Application Service is unavailable");
        }
        if (response.status === 401) throw new UnauthorizedException();
        if (response.status === 403 || response.status === 404) throw new ForbiddenException("Recruiter cannot access this job or application");
        if (!response.ok) throw new BadGatewayException("Application Service is unavailable");
        try { return await response.json(); }
        catch { throw new BadGatewayException("Application Service returned invalid JSON"); }
    }
}
