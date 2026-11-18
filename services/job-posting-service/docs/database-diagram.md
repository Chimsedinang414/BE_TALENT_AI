# Sơ đồ database — Job Posting Service

Sơ đồ theo migration V1–V4 trong `src/main/resources/db/migration` và script khởi tạo `infrastructure/scripts/db-init/01_init_postgres.sql`. Các bảng thuộc schema `jobs`.

```mermaid
erDiagram
    job_categories o|--o{ job_posts : category_id
    job_posts ||--o{ job_requirement_skills : job_post_id
    skills ||--o{ job_requirement_skills : skill_id
    job_posts ||--o{ saved_jobs : job_post_id

    job_categories {
        bigint category_id PK
        varchar_100 category_name UK
        text description
    }

    skills {
        bigint skill_id PK
        varchar_100 skill_name UK
    }

    job_posts {
        uuid job_post_id PK
        uuid company_id
        uuid created_by
        bigint category_id FK
        varchar_200 title
        text description
        text requirements
        text benefits
        bigint salary_min
        bigint salary_max
        varchar_3 salary_currency
        boolean is_salary_negotiable
        varchar_500 location
        varchar_255 experience_level
        varchar_255 job_type
        varchar_255 work_mode
        integer head_count
        timestamptz deadline
        varchar_255 post_status
        bigint view_count
        bigint application_count
        timestamptz published_at
        timestamptz created_at
        timestamptz updated_at
        boolean is_deleted
        timestamptz deleted_at
        timestamptz closed_at
        varchar_500 close_reason
        bigint version
    }

    job_requirement_skills {
        uuid job_post_id PK,FK
        bigint skill_id PK,FK
    }

    saved_jobs {
        uuid id PK
        uuid user_id
        uuid job_post_id FK
        timestamptz created_at
    }

    company_visibility {
        uuid company_id PK
        boolean eligible
        timestamptz checked_at
    }

    outbox {
        bigserial id PK
        varchar_100 aggregate_type
        varchar_100 aggregate_id
        varchar_100 event_type
        jsonb payload
        timestamptz created_at
        timestamptz published_at
        integer retry_count
    }
```

## Quan hệ và ràng buộc

- `PK`: khóa chính; `FK`: khóa ngoại; `UK`: giá trị duy nhất. `varchar_N` biểu diễn `VARCHAR(N)`.
- Một danh mục có nhiều tin tuyển dụng; mỗi tin có thể chưa có danh mục (`category_id` cho phép `NULL`).
- `job_posts` và `skills` có quan hệ nhiều–nhiều qua `job_requirement_skills`, với khóa chính ghép `(job_post_id, skill_id)`.
- Một tin có nhiều lượt lưu; `saved_jobs` có ràng buộc duy nhất trên cặp `(user_id, job_post_id)`.
- Khi xóa vật lý một tin, các bản ghi tương ứng trong `job_requirement_skills` và `saved_jobs` bị xóa theo (`ON DELETE CASCADE`).
- `job_posts.company_id`, `job_posts.created_by` và `saved_jobs.user_id` là ID tham chiếu bên ngoài service, không có khóa ngoại trong database này.
- `company_visibility` lưu trạng thái xác minh công ty; không có khóa ngoại với `job_posts`. Cột `valid_until` đã được xóa ở migration V4.
- `outbox` do hạ tầng tạo để lưu sự kiện cần phát đi; không có khóa ngoại tới các bảng nghiệp vụ.
- `salary_min` và `salary_max` không âm, đồng thời `salary_min <= salary_max`; `head_count > 0`; các bộ đếm không âm.
- Tin hỗ trợ xóa mềm qua `is_deleted` và `deleted_at`; ràng buộc yêu cầu `is_deleted = (deleted_at IS NOT NULL)`.

## Giá trị enum

| Cột | Giá trị |
| --- | --- |
| `post_status` | `DRAFT`, `ACTIVE`, `PAUSED`, `CLOSED`, `EXPIRED` |
| `experience_level` | `INTERN`, `FRESHER`, `JUNIOR`, `MIDDLE`, `SENIOR`, `EXPERT` |
| `job_type` | `FULL_TIME`, `PART_TIME`, `CONTRACT`, `INTERNSHIP`, `FREELANCE` |
| `work_mode` | `ONSITE`, `HYBRID`, `REMOTE` |

## Mã nguồn tham chiếu

- [V1 — Các bảng nghiệp vụ](../src/main/resources/db/migration/V1__create_job_tables.sql)
- [V3 — Vòng đời tin và trạng thái công ty](../src/main/resources/db/migration/V3__job_lifecycle_and_company_visibility.sql)
- [V4 — Bỏ thời hạn xác minh công ty](../src/main/resources/db/migration/V4__company_verification_does_not_expire.sql)
- [Script hạ tầng — bảng outbox](../../../infrastructure/scripts/db-init/01_init_postgres.sql)
