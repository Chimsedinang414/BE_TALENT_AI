# ADR-001: Áp dụng kiến trúc Microservice theo Framework 2-4-6

## Status

**Accepted** — 2026-10-14

## Context

Hệ thống Search Job Platform cần kiến trúc backend có khả năng:
- Mở rộng từng thành phần độc lập
- Phân quyền dữ liệu rõ ràng theo từng service
- Hỗ trợ nhiều loại storage phù hợp (polyglot persistence)
- Cho phép các team phát triển song song

README gốc đã phác thảo kiến trúc microservice nhưng chưa có framework thiết kế cụ thể.

## Decision

Áp dụng **Framework 2-4-6** cho thiết kế kiến trúc:

### "2" — Hai hình thức giao tiếp
1. **Synchronous**: REST (client-facing) + gRPC (inter-service)
2. **Asynchronous**: Event Bus (Kafka) với Transactional Outbox Pattern

### "4" — Bốn nhóm pattern
1. **Decomposition**: Bounded Context (DDD) — 8 services
2. **Data Management**: Database-per-Service, CQRS, Saga, Outbox
3. **Communication**: API Gateway, Service Discovery, Circuit Breaker
4. **Observability**: Distributed Tracing, Centralized Logging, Metrics

### "6" — Sáu nguyên lý thiết kế
1. Single Responsibility
2. Decentralized Data Management
3. Loose Coupling
4. High Cohesion
5. Failure Isolation
6. Infrastructure Automation

## Consequences

### Positive
- Ranh giới rõ ràng giữa các domain, dễ phát triển song song
- Database isolation đảm bảo bảo mật data layer
- Framework 2-4-6 cung cấp checklist thiết kế nhất quán
- Event-driven cho phép scale từng consumer độc lập

### Negative
- Chi phí vận hành cao hơn monolith (nhiều DB, broker, monitoring)
- Latency tăng do inter-service communication
- Cần team có kinh nghiệm distributed systems
- Eventual consistency đòi hỏi thiết kế compensating transactions

### Risks
- Over-engineering nếu traffic ban đầu thấp
- Distributed transaction failures nếu Saga chưa thiết kế kỹ
- Schema evolution giữa services nếu event versioning không nhất quán

## References
- README.md — Kiến trúc đề xuất ban đầu
- architecture_246.md — Tài liệu thiết kế chi tiết
