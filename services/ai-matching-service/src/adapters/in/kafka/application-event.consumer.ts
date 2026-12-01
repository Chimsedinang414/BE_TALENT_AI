import {
    Injectable,
    Logger,
    type OnModuleDestroy,
    type OnModuleInit,
} from "@nestjs/common";
import { Kafka, type Consumer, type Producer } from "kafkajs";
import {
    ApplicationEventMatchingService,
    type ApplicationCreatedEvent,
} from "../../../core/application/application-event-matching.service.js";
import { ScorerUnavailableError } from "../../../core/ports/match-scorer.js";

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const mainTopic =
    process.env.MATCHING_APPLICATION_TOPIC ?? "searchjob.application.events";
const retryTopics = [
    "searchjob.matching.retry.1m",
    "searchjob.matching.retry.5m",
    "searchjob.matching.retry.15m",
];
const dlqTopic = "searchjob.matching.dlq";
const delays = [60_000, 300_000, 900_000];

function header(
    value: Buffer | string | Array<Buffer | string> | undefined,
): string | undefined {
    return value === undefined
        ? undefined
        : (Array.isArray(value) ? value[0] : value).toString();
}

@Injectable()
export class ApplicationEventConsumer implements OnModuleInit, OnModuleDestroy {
    private readonly log = new Logger(ApplicationEventConsumer.name);
    private readonly kafka = new Kafka({
        clientId: "ai-matching-service",
        brokers: (process.env.KAFKA_BROKERS ?? "localhost:9092").split(","),
    });
    private readonly consumer: Consumer = this.kafka.consumer({
        groupId: "ai-matching-service",
    });
    private readonly producer: Producer = this.kafka.producer();
    readonly metrics = { processed: 0, duplicates: 0, failed: 0, dlq: 0 };
    constructor(private readonly matching: ApplicationEventMatchingService) {}

    async onModuleInit(): Promise<void> {
        if (process.env.MATCHING_KAFKA_ENABLED === "false") return;
        const admin = this.kafka.admin();
        await admin.connect();
        try {
            await admin.createTopics({
                topics: [mainTopic, ...retryTopics, dlqTopic].map((topic) => ({
                    topic,
                    numPartitions: 6,
                })),
            });
        } finally {
            await admin.disconnect();
        }
        await this.producer.connect();
        await this.consumer.connect();
        for (const topic of [mainTopic, ...retryTopics])
            await this.consumer.subscribe({ topic, fromBeginning: true });
        await this.consumer.run({
            partitionsConsumedConcurrently: 4,
            eachMessage: async ({ topic, partition, message, heartbeat }) => {
                let eventId = header(message.headers?.event_id);
                const attempt = Number(header(message.headers?.attempt) ?? 0);
                const location = `topic=${topic} partition=${partition} offset=${message.offset} attempt=${attempt}`;
                const due = Number(header(message.headers?.not_before) ?? 0);
                const raw = message.value?.toString() ?? "";
                let event: ApplicationCreatedEvent;
                try {
                    const parsed: unknown = JSON.parse(raw);
                    if (!parsed || typeof parsed !== "object")
                        throw new Error("Event must be an object");
                    const record = parsed as Record<string, unknown>;
                    if (typeof record.event_id === "string")
                        eventId = record.event_id;
                    if (record.event_type !== "application.created") return;
                    const payload = record.payload as
                        | Record<string, unknown>
                        | undefined;
                    if (
                        !uuid.test(String(record.event_id ?? "")) ||
                        !payload ||
                        !uuid.test(String(payload.application_id ?? "")) ||
                        !uuid.test(String(payload.job_id ?? "")) ||
                        !uuid.test(String(payload.applicant_id ?? ""))
                    )
                        throw new Error("Invalid application.created payload");
                    event = record as unknown as ApplicationCreatedEvent;
                } catch (error) {
                    await this.deadLetter(raw, eventId, error, location);
                    return;
                }
                const context = `event_id=${event.event_id} application_id=${event.payload.application_id} ${location}`;
                this.log.log(`stage=received ${context}`);
                while (Date.now() < due) {
                    await new Promise((resolve) =>
                        setTimeout(resolve, Math.min(2000, due - Date.now())),
                    );
                    await heartbeat();
                }
                try {
                    let heartbeatInFlight = false;
                    const heartbeatInterval = setInterval(() => {
                        if (heartbeatInFlight) return;
                        heartbeatInFlight = true;
                        void heartbeat()
                            .catch((error: unknown) =>
                                this.log.warn(`stage=heartbeat_failed ${context} error=${String(error)}`),
                            )
                            .finally(() => {
                                heartbeatInFlight = false;
                            });
                    }, 2000);
                    let outcome: "processed" | "duplicate";
                    try {
                        outcome = await this.matching.process(event);
                    } finally {
                        clearInterval(heartbeatInterval);
                    }
                    this.metrics[
                        outcome === "processed" ? "processed" : "duplicates"
                    ]++;
                    this.log.log(
                        `stage=${outcome === "processed" ? "completed" : "duplicate"} ${context}`,
                    );
                } catch (error) {
                    this.metrics.failed++;
                    const code =
                        typeof error === "object" &&
                        error !== null &&
                        "code" in error
                            ? Number(error.code)
                            : NaN;
                    const transient =
                        error instanceof ScorerUnavailableError ||
                        [4, 8, 13, 14].includes(code) ||
                        (error instanceof Error &&
                            /timed? out|unavailable|ECONNRESET|ECONNREFUSED|fetch failed/i.test(
                                error.message,
                            ));
                    this.log.error(
                        `stage=failed ${context} error=${String(error)}`,
                        error instanceof Error ? error.stack : undefined,
                    );
                    if (transient && attempt < retryTopics.length) {
                        const retryTopic = retryTopics[attempt];
                        const notBefore = Date.now() + delays[attempt];
                        await this.producer.send({
                            topic: retryTopic,
                            messages: [
                                {
                                    key: event.payload.application_id,
                                    value: raw,
                                    headers: {
                                        event_id: event.event_id,
                                        attempt: String(attempt + 1),
                                        not_before: String(notBefore),
                                    },
                                },
                            ],
                        });
                        this.log.warn(
                            `stage=retry_scheduled ${context} retry_topic=${retryTopic} next_attempt=${attempt + 1} not_before=${new Date(notBefore).toISOString()}`,
                        );
                    } else {
                        await this.deadLetter(
                            raw,
                            event.event_id,
                            error,
                            `${location} application_id=${event.payload.application_id}`,
                        );
                    }
                }
            },
        });
    }

    private async deadLetter(
        raw: string,
        eventId: string | undefined,
        error: unknown,
        context: string,
    ): Promise<void> {
        const reason = error instanceof Error ? error.message : String(error);
        await this.producer.send({
            topic: dlqTopic,
            messages: [
                {
                    key: eventId ?? null,
                    value: JSON.stringify({
                        event_id: eventId ?? null,
                        reason,
                        original_event: raw,
                        failed_at: new Date().toISOString(),
                    }),
                },
            ],
        });
        this.metrics.dlq++;
        this.log.error(
            `stage=dlq event_id=${eventId ?? "unknown"} ${context} dlq_reason=${reason}`,
        );
    }

    async onModuleDestroy(): Promise<void> {
        if (process.env.MATCHING_KAFKA_ENABLED === "false") return;
        await this.consumer.disconnect();
        await this.producer.disconnect();
    }
}
