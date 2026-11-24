import { BadGatewayException, ForbiddenException, Injectable, UnauthorizedException } from "@nestjs/common";
import { createHash } from "node:crypto";
import type { CandidateResume, CandidateResumeProvider } from "../../../core/ports/candidate-resume.provider.js";

const MAXIMUM_CV_SIZE = 5 * 1024 * 1024;

@Injectable()
export class CandidateResumeClient implements CandidateResumeProvider {
    private readonly profileServiceUrl = process.env.PROFILE_SERVICE_URL ?? "http://localhost:3002";

    async getOwnedResume(cvId: string, bearer: string): Promise<CandidateResume> {
        let response: Response;
        try {
            response = await fetch(new URL("/api/v1/cvs", this.profileServiceUrl), {
                headers: { authorization: bearer },
                signal: AbortSignal.timeout(5000),
                redirect: "error",
            });
        } catch {
            throw new BadGatewayException("Profile Service is unavailable");
        }
        if (response.status === 401) throw new UnauthorizedException();
        if (response.status === 403) throw new ForbiddenException();
        if (!response.ok) throw new BadGatewayException("Profile Service could not list CVs");

        let body: unknown;
        try {
            body = await response.json();
        } catch {
            throw new BadGatewayException("Profile Service returned invalid CV data");
        }
        if (!body || typeof body !== "object" || !("data" in body)) {
            throw new BadGatewayException("Profile Service returned invalid CV data");
        }
        const data = Array.isArray(body.data) ? body.data :
            body.data && typeof body.data === "object" && "items" in body.data
                ? body.data.items : undefined;
        if (!Array.isArray(data)) {
            throw new BadGatewayException("Profile Service returned invalid CV data");
        }
        const resume = data.find((item: unknown) =>
            item !== null && typeof item === "object" && "id" in item &&
            (item.id === cvId || ("cvId" in item && item.cvId === cvId)),
        ) as CandidateResume | undefined;
        if (!resume) throw new ForbiddenException("CV does not belong to this candidate");
        if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(resume.userId) ||
            !resume.fileUrl || !resume.fileName || !resume.contentType) {
            throw new BadGatewayException("CV metadata is incomplete");
        }
        return resume;
    }

    async download(resume: CandidateResume): Promise<{ document: Uint8Array; hash: string }> {
        let url: URL;
        try {
            url = new URL(resume.fileUrl);
        } catch {
            throw new BadGatewayException("CV download URL is invalid");
        }
        if (url.protocol !== "https:" || url.hostname !== "res.cloudinary.com") {
            throw new BadGatewayException("CV download URL is invalid");
        }
        let response: Response;
        try {
            response = await fetch(url, { signal: AbortSignal.timeout(10000), redirect: "error" });
        } catch {
            throw new BadGatewayException("Could not download CV");
        }
        if (!response.ok || !response.body) throw new BadGatewayException("Could not download CV");

        const chunks: Uint8Array[] = [];
        let size = 0;
        try {
            for await (const chunk of response.body) {
                size += chunk.length;
                if (size > MAXIMUM_CV_SIZE) throw new BadGatewayException("CV exceeds 5 MB");
                chunks.push(chunk);
            }
        } catch (error) {
            if (error instanceof BadGatewayException) throw error;
            throw new BadGatewayException("Could not download CV");
        }
        if (size === 0) throw new BadGatewayException("CV is empty");
        const document = new Uint8Array(size);
        let offset = 0;
        for (const chunk of chunks) {
            document.set(chunk, offset);
            offset += chunk.length;
        }
        return { document, hash: createHash("sha256").update(document).digest("hex") };
    }
}
