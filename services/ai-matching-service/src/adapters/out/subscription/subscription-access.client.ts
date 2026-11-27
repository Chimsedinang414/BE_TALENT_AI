import { BadGatewayException, ForbiddenException, Injectable, UnauthorizedException } from "@nestjs/common";

@Injectable()
export class SubscriptionAccessClient {
    private readonly baseUrl = process.env.SUBSCRIPTION_SERVICE_URL ?? "http://localhost:3009";

    async requireAiMatching(bearer: string): Promise<void> {
        if (!bearer?.startsWith("Bearer ")) throw new UnauthorizedException();
        let response: Response;
        try {
            response = await fetch(new URL("/api/v1/subscriptions/me", this.baseUrl), {
                headers: { authorization: bearer },
                signal: AbortSignal.timeout(5000),
            });
        } catch {
            throw new BadGatewayException("Subscription Service is unavailable");
        }
        if (response.status === 401) throw new UnauthorizedException();
        if (response.status === 403) throw new ForbiddenException("Recruiter subscription access required");
        if (!response.ok) throw new BadGatewayException("Subscription Service is unavailable");

        let subscription;
        try { subscription = await response.json(); }
        catch { throw new BadGatewayException("Subscription Service returned invalid JSON"); }
        if (!subscription || typeof subscription !== "object" ||
            typeof subscription.status !== "string" ||
            typeof subscription.startedAt !== "string" || !Number.isFinite(Date.parse(subscription.startedAt)) ||
            typeof subscription.expiresAt !== "string" || !Number.isFinite(Date.parse(subscription.expiresAt)) ||
            !subscription.quotas || typeof subscription.quotas !== "object") {
            throw new BadGatewayException("Subscription Service returned invalid subscription data");
        }

        const now = Date.now();
        if (subscription.status !== "ACTIVE" || Date.parse(subscription.startedAt) > now ||
            Date.parse(subscription.expiresAt) <= now || subscription.quotas.AI_MATCHING?.limit !== true) {
            throw new ForbiddenException({
                statusCode: 403,
                code: "UPGRADE_REQUIRED",
                message: "Gói dịch vụ hiện tại không hỗ trợ AI Matching. Vui lòng nâng cấp tài khoản.",
                feature: "AI_MATCHING",
            });
        }
    }
}
