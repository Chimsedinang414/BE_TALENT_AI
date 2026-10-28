# ADR-002: Database-per-Service với Schema-Level Isolation

## Status

**Accepted** — 2026-10-14

## Context

Hệ thống gồm 8 microservices, mỗi service quản lý một bounded context riêng. Cần đảm bảo:
- Không service nào truy cập trực tiếp database của service khác
- Quyền truy cập DB được enforce ở cấp infrastructure, không chỉ dựa vào code convention
- Principle of least privilege cho database credentials

### Các option đã xem xét

| Option | Ưu điểm | Nhược điểm |
|---|---|---|
| Shared DB + code convention | Đơn giản, ít overhead | Không enforce được, dễ vi phạm |
| Shared DB + schema separation | Vừa phải, có isolation | Cùng instance, blast radius lớn |
| **Database-per-Service + DB User riêng** | Isolation tốt nhất, enforce ở infra | Chi phí vận hành cao hơn |
| DB-per-Service + RLS | Isolation tốt + row-level | Phức tạp, khó debug |

## Decision

Chọn **Database-per-Service + DB User/Role riêng cho mỗi service**:

1. Mỗi service có database riêng trên cùng PostgreSQL cluster (dev) hoặc instance riêng (prod)
2. Mỗi service có DB user riêng (`svc_auth`, `svc_company`, etc.)
3. DB user chỉ được GRANT quyền vào đúng database + schema của mình
4. REVOKE CONNECT FROM PUBLIC trên tất cả databases
5. Không service nào có quyền SUPERUSER, CREATE DATABASE, CREATE ROLE
6. MongoDB tương tự: user riêng cho mỗi database
7. Mọi thay đổi schema phải được version hóa và commit cùng service; PostgreSQL dùng Flyway, MongoDB dùng script migration có version.

## Consequences

### Positive
- Enforcement ở infrastructure level — không phụ thuộc developer discipline
- Blast radius giới hạn khi credentials bị compromise
- Audit trail rõ ràng per service
- Dễ backup/restore từng service database độc lập

### Negative
- Cần quản lý nhiều credentials (giải quyết bằng Secret Manager)
- Cross-service queries không thể, phải qua API hoặc event
- DB migration scripts phải chạy với đúng user context
- Môi trường local dùng service credentials để chạy Flyway trên schema của chính service; production nên cấp quyền migration riêng nếu cần tách quyền DDL khỏi runtime.

## References
- infrastructure/scripts/db-init/01_init_postgres.sql
- infrastructure/scripts/db-init/V001__initial_mongodb_schema.js

## Local development

- Mỗi developer chạy `docker compose -f docker-compose.infra.yml up -d` để tạo DB local riêng trên máy mình.
- PostgreSQL roles, databases và schema ban đầu được tạo khi volume mới khởi tạo. Flyway áp dụng migration của auth-service khi service khởi động.
- MongoDB bootstrap (users, collections, validators, indexes) chạy khi volume MongoDB được tạo lần đầu; migration có ledger có thể chạy lại an toàn sau khi pull code bằng lệnh trong README.
- Khi có migration mới, commit file migration cùng code service. Không chia sẻ hoặc commit database volume/dump.
- Nếu `.env` thay đổi password sau khi volume đã được tạo, cần cập nhật credentials trong DB hiện tại hoặc tạo lại volume local; việc tạo lại xóa toàn bộ dữ liệu local.
