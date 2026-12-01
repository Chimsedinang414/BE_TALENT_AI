import { Controller, Get, Header } from "@nestjs/common";
import { ApplicationEventConsumer } from "../kafka/application-event.consumer.js";
import { AiServerScorer } from "../../out/ai/ai-server.scorer.js";
import { Kafka } from "kafkajs";

@Controller("metrics")
export class MetricsController {
    constructor(
        private readonly events: ApplicationEventConsumer,
        private readonly ai: AiServerScorer,
    ) {}
    @Get()
    @Header("Content-Type", "text/plain; version=0.0.4")
    async get(): Promise<string> {
        const m = this.events.metrics;
        let lag = 0;
        let dlqDepth = 0;
        if (process.env.MATCHING_KAFKA_ENABLED !== "false") {
            const admin = new Kafka({
                clientId: "ai-matching-metrics",
                brokers: (process.env.KAFKA_BROKERS ?? "localhost:9092").split(
                    ",",
                ),
            }).admin();
            await admin.connect();
            try {
                const topics = [
                    process.env.MATCHING_APPLICATION_TOPIC ??
                        "searchjob.application.events",
                    "searchjob.matching.retry.1m",
                    "searchjob.matching.retry.5m",
                    "searchjob.matching.retry.15m",
                ];
                const committed = await admin.fetchOffsets({
                    groupId: "ai-matching-service",
                    topics,
                });
                for (const topic of topics) {
                    const offsets = await admin.fetchTopicOffsets(topic);
                    const group = committed.find(
                        (item) => item.topic === topic,
                    );
                    for (const offset of offsets) {
                        const current = group?.partitions.find(
                            (item) => item.partition === offset.partition,
                        )?.offset;
                        lag += Math.max(
                            0,
                            Number(offset.high) -
                                Number(
                                    current && current !== "-1"
                                        ? current
                                        : offset.low,
                                ),
                        );
                    }
                }
                const dlqOffsets = await admin.fetchTopicOffsets(
                    "searchjob.matching.dlq",
                );
                dlqDepth = dlqOffsets.reduce(
                    (sum, item) => sum + Number(item.high) - Number(item.low),
                    0,
                );
            } finally {
                await admin.disconnect();
            }
        }
        return [
            `matching_events_processed_total ${m.processed}`,
            `matching_events_duplicate_total ${m.duplicates}`,
            `matching_events_failed_total ${m.failed}`,
            `matching_events_dlq_total ${m.dlq}`,
            `matching_consumer_lag ${lag}`,
            `matching_dlq_retained_messages ${dlqDepth}`,
            `matching_ai_calls_total ${this.ai.metrics.calls}`,
            `matching_ai_failures_total ${this.ai.metrics.failures}`,
            `matching_ai_failure_ratio ${this.ai.metrics.calls ? this.ai.metrics.failures / this.ai.metrics.calls : 0}`,
            `matching_ai_circuit_breaker_open ${this.ai.breakerState === "open" ? 1 : 0}`,
            "",
        ].join("\n");
    }
}
