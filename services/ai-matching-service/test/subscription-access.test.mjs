import assert from "node:assert/strict";
import { test } from "node:test";
import { SubscriptionAccessClient } from "../dist/adapters/out/subscription/subscription-access.client.js";
import { RecruiterResultsService } from "../dist/core/application/recruiter-results.service.js";

function subscription(enabled, overrides = {}) {
    return { status: "ACTIVE", startedAt: new Date(Date.now() - 60000).toISOString(),
        expiresAt: new Date(Date.now() + 60000).toISOString(),
        quotas: { AI_MATCHING: { limit: enabled, used: 0, remaining: enabled } }, ...overrides };
}

test("subscription authorization uses the caller token and current feature rules", async t => {
    const originalFetch = globalThis.fetch;
    const originalUrl = process.env.SUBSCRIPTION_SERVICE_URL;
    process.env.SUBSCRIPTION_SERVICE_URL = "http://subscription.test:3009";
    try {
        const client = new SubscriptionAccessClient();
        for (const [name, body, status] of [
            ["Basic", subscription(true), 200],
            ["Pro", subscription(true), 200],
            ["Free", subscription(false), 403],
            ["expired", subscription(true, { expiresAt: new Date(0).toISOString() }), 403],
            ["cancelled", subscription(true, { status: "CANCELLED" }), 403],
            ["future", subscription(true, { startedAt: new Date(Date.now() + 60000).toISOString() }), 403],
            ["missing feature", subscription(true, { quotas: {} }), 403],
            ["string true does not grant access", subscription("true"), 403],
            ["invalid payload", {}, 502],
        ]) {
            await t.test(name, async () => {
                globalThis.fetch = async (url, options) => {
                    assert.equal(url.toString(), "http://subscription.test:3009/api/v1/subscriptions/me");
                    assert.equal(options.headers.authorization, "Bearer recruiter");
                    return Response.json(body);
                };
                if (status === 200) await client.requireAiMatching("Bearer recruiter");
                else await assert.rejects(client.requireAiMatching("Bearer recruiter"), error => {
                    assert.equal(error.getStatus(), status);
                    if (status === 403) assert.equal(error.getResponse().code, "UPGRADE_REQUIRED");
                    return true;
                });
            });
        }
        for (const status of [401, 403, 500]) {
            globalThis.fetch = async () => new Response(null, { status });
            await assert.rejects(client.requireAiMatching("Bearer recruiter"), error =>
                error.getStatus() === (status === 500 ? 502 : status) &&
                error.getResponse().code !== "UPGRADE_REQUIRED");
        }
        globalThis.fetch = async () => { throw new Error("timeout"); };
        await assert.rejects(client.requireAiMatching("Bearer recruiter"), error => error.getStatus() === 502);
        globalThis.fetch = async () => new Response("invalid JSON");
        await assert.rejects(client.requireAiMatching("Bearer recruiter"), error => error.getStatus() === 502);
        globalThis.fetch = async () => { throw new Error("must not fetch without bearer"); };
        await assert.rejects(client.requireAiMatching(undefined), error => error.getStatus() === 401);
    } finally {
        globalThis.fetch = originalFetch;
        if (originalUrl === undefined) delete process.env.SUBSCRIPTION_SERVICE_URL;
        else process.env.SUBSCRIPTION_SERVICE_URL = originalUrl;
    }
});

test("all recruiter result operations deny Free before reading matching data", async () => {
    const client = { async requireAiMatching(bearer) {
        assert.equal(bearer, "Bearer recruiter");
        throw new Error("UPGRADE_REQUIRED");
    } };
    const db = new Proxy({}, { get() { throw new Error("DB must not be read"); } });
    const access = { async applicationJob() { return "job"; }, async requireJobAccess() {} };
    const service = new RecruiterResultsService(db, access, client);
    await assert.rejects(service.one("application", "Bearer recruiter"), /UPGRADE_REQUIRED/);
    await assert.rejects(service.batch("job", ["application"], "Bearer recruiter"), /UPGRADE_REQUIRED/);
    await assert.rejects(service.rankings("job", 0, 20, "Bearer recruiter"), /UPGRADE_REQUIRED/);
});
