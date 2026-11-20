#!/usr/bin/env python3
import argparse
import hashlib
import json
import os
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

import bcrypt
import psycopg

ROOT = Path(__file__).resolve().parents[2]
DATA_FILE = ROOT / "shared" / "img" / "company-data.json"
ASSET_ROOT = ROOT / "shared" / "img"


def load_env(path):
    env = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        raw = raw.strip()
        if raw and not raw.startswith("#") and "=" in raw:
            key, value = raw.split("=", 1)
            env[key.strip()] = value.strip().strip('"').strip("'")
    return env


def deterministic_uuid(namespace, value):
    return uuid.uuid5(namespace, value)


def tax_code(name):
    slug = "".join(ch if ch.isalnum() else "-" for ch in name.upper())
    slug = "-".join(part for part in slug.split("-") if part)
    return f"DEMO-{slug[:42]}"


def infer_category(company, posting):
    title = (posting.get("title") or "").lower()
    industry = (company.get("industry") or "").lower()
    if any(word in title for word in ("engineer", "developer", "software", "it ", "data")):
        return "Software Engineering"
    if any(word in industry for word in ("technology", "bank", "financial", "software", "internet")):
        return "Software Engineering"
    if any(word in title for word in ("analyst", "model", "data")):
        return "Data and AI"
    if any(word in title for word in ("design", "creative", "product")):
        return "Product and Design"
    return "Software Engineering"


def infer_skills(company, posting):
    text = " ".join([
        posting.get("title") or "",
        posting.get("summary") or "",
        posting.get("role") or "",
        company.get("industry") or "",
    ]).lower()
    result = []
    mapping = [
        ("java", "Java"),
        ("python", "Python"),
        ("javascript", "JavaScript"),
        ("react", "React"),
        ("spring", "Spring Boot"),
        ("postgre", "PostgreSQL"),
        ("sql", "SQL"),
        ("docker", "Docker"),
        ("kafka", "Kafka"),
        ("figma", "Figma"),
    ]
    for needle, skill in mapping:
        if needle in text:
            result.append(skill)
    if not result:
        result.append("Java" if "bank" not in text else "SQL")
    return result


def mime_for(path):
    suffix = path.suffix.lower()
    return {
        ".webp": "image/webp",
        ".svg": "image/svg+xml",
        ".png": "image/png",
    }.get(suffix)


def source_format(path):
    return {
        ".webp": "WEBP",
        ".svg": "SVG",
        ".png": "PNG",
    }.get(path.suffix.lower())


def parse_deadline(posting):
    value = posting.get("deadline")
    if value:
        try:
            return datetime.strptime(value, "%Y-%m-%d").replace(tzinfo=timezone.utc)
        except ValueError:
            pass
    return datetime.now(timezone.utc) + timedelta(days=60)


def upload_logo(cloudinary, company_id, company, skip_cloudinary):
    filename = company.get("localLogoFile")
    if not filename:
        return None
    source = ASSET_ROOT / filename
    if not source.is_file():
        return None
    if skip_cloudinary:
        return {
            "secure_url": None,
            "public_id": None,
            "source": source,
            "mime": mime_for(source),
            "format": source_format(source),
        }

    public_id = f"searchjob/demo/companies/{company_id}/logo"
    result = cloudinary.uploader.upload(
        str(source),
        public_id=public_id,
        overwrite=True,
        invalidate=True,
        resource_type="image",
        folder="",
    )
    secure_url = result.get("secure_url")
    returned_id = result.get("public_id")
    if not secure_url or not returned_id:
        raise RuntimeError(f"Cloudinary returned incomplete result for {company['name']}")
    return {
        "secure_url": secure_url,
        "public_id": returned_id,
        "source": source,
        "mime": mime_for(source),
        "format": source_format(source),
    }


def create_asset_table(cur):
    cur.execute("""
        CREATE TABLE IF NOT EXISTS company.company_assets (
            id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
            company_id UUID,
            company_name VARCHAR(255) NOT NULL,
            asset_kind VARCHAR(50) NOT NULL,
            source_format VARCHAR(20) NOT NULL,
            mime_type VARCHAR(100) NOT NULL,
            original_filename VARCHAR(512) NOT NULL,
            original_file_path VARCHAR(2048),
            normalized_file_path VARCHAR(2048),
            cloudinary_url VARCHAR(2048),
            cloudinary_public_id VARCHAR(512),
            source_url VARCHAR(2048),
            license VARCHAR(100),
            sha256 CHAR(64) NOT NULL,
            file_size_bytes BIGINT NOT NULL,
            original_width INTEGER,
            original_height INTEGER,
            normalized_width INTEGER,
            normalized_height INTEGER,
            is_primary BOOLEAN NOT NULL DEFAULT TRUE,
            created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
            updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
        )
    """)
    cur.execute("ALTER TABLE company.company_assets ALTER COLUMN company_id DROP NOT NULL")
    cur.execute("""
        ALTER TABLE company.company_assets
        ADD COLUMN IF NOT EXISTS cloudinary_url VARCHAR(2048),
        ADD COLUMN IF NOT EXISTS cloudinary_public_id VARCHAR(512)
    """)
    cur.execute("""
        CREATE UNIQUE INDEX IF NOT EXISTS uq_company_assets_sha256
        ON company.company_assets (sha256)
    """)
    cur.execute("""
        CREATE UNIQUE INDEX IF NOT EXISTS uq_company_assets_primary
        ON company.company_assets (company_name, asset_kind)
        WHERE is_primary
    """)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--execute", action="store_true")
    parser.add_argument("--skip-cloudinary", action="store_true")
    args = parser.parse_args()

    env = load_env(ROOT / ".env")
    dsn = env["DATABASE_URL_UNPOOLED"]
    data = json.loads(DATA_FILE.read_text(encoding="utf-8"))
    password_hash = bcrypt.hashpw(b"DemoPass123!", bcrypt.gensalt(rounds=12)).decode()

    print("DRY-RUN" if not args.execute else "EXECUTE")
    print(f"Companies: {len(data['companies'])}")
    direct_postings = sum(len(c.get("jobPostings", [])) for c in data["companies"])
    list_postings = sum(len(c.get("listOnlyPostings", [])) for c in data["companies"])
    print(f"Individual postings: {direct_postings}")
    print(f"List-only postings: {list_postings}")
    print("Excluded: related-parent-company postings")
    if not args.execute:
        return

    import cloudinary
    import cloudinary.uploader
    if not args.skip_cloudinary:
        cloudinary.config(
            cloud_name=env["CLOUDINARY_CLOUD_NAME"],
            api_key=env["CLOUDINARY_API_KEY"],
            api_secret=env["CLOUDINARY_API_SECRET"],
            secure=True,
        )

    namespace_company = uuid.uuid5(uuid.NAMESPACE_URL, "talentai.demo.company")
    namespace_recruiter = uuid.uuid5(uuid.NAMESPACE_URL, "talentai.demo.recruiter")
    namespace_job = uuid.uuid5(uuid.NAMESPACE_URL, "talentai.demo.job")

    with psycopg.connect(dsn, sslmode="require") as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                cur.execute("""
                    INSERT INTO auth.roles(name, description)
                    VALUES ('RECRUITER', 'Recruiter and employer managing job postings and candidates')
                    ON CONFLICT(name) DO UPDATE SET description = EXCLUDED.description
                """)
                cur.execute("""
                    INSERT INTO auth.roles(name, description)
                    VALUES ('CANDIDATE', 'Job seeker candidate applying for jobs')
                    ON CONFLICT(name) DO NOTHING
                """)

                cur.execute("INSERT INTO company.industries(industry_name) VALUES ('Sample / Demo Industries') ON CONFLICT(industry_name) DO NOTHING")
                cur.execute("INSERT INTO jobs.job_categories(category_name, description) VALUES ('Software Engineering','Software development and engineering'), ('Data and AI','Data engineering, analytics and artificial intelligence'), ('Product and Design','Product management and design') ON CONFLICT(category_name) DO NOTHING")
                cur.execute("""
                    INSERT INTO jobs.skills(skill_name) VALUES
                    ('Java'),('Spring Boot'),('PostgreSQL'),('Docker'),('Kafka'),
                    ('Python'),('JavaScript'),('React'),('Figma'),('SQL')
                    ON CONFLICT(skill_name) DO NOTHING
                """)
                cur.execute("""
                    CREATE TABLE IF NOT EXISTS jobs.company_visibility (
                        company_id UUID PRIMARY KEY,
                        eligible BOOLEAN NOT NULL,
                        checked_at TIMESTAMPTZ NOT NULL,
                        valid_until TIMESTAMPTZ
                    )
                """)
                cur.execute("""
                    ALTER TABLE jobs.company_visibility
                    ADD COLUMN IF NOT EXISTS valid_until TIMESTAMPTZ
                """)
                create_asset_table(cur)

                for company in data["companies"]:
                    name = company["name"]
                    recruiter_id = deterministic_uuid(namespace_recruiter, name)
                    company_id = deterministic_uuid(namespace_company, name)
                    email = f"demo.{hashlib.sha1(name.encode()).hexdigest()[:12]}@talentai.demo"
                    display_name = f"{name} Recruiter"

                    cur.execute("""
                        INSERT INTO auth.users(id,email,password_hash,display_name,status,is_email_verified,created_at,updated_at)
                        VALUES (%s,%s,%s,%s,'ACTIVE',TRUE,NOW(),NOW())
                        ON CONFLICT(email) DO UPDATE SET
                            password_hash = EXCLUDED.password_hash,
                            display_name = EXCLUDED.display_name,
                            status = 'ACTIVE',
                            is_email_verified = TRUE,
                            updated_at = NOW()
                        RETURNING id
                    """, (recruiter_id, email, password_hash, display_name))
                    recruiter_id = cur.fetchone()[0]

                    cur.execute("""
                        INSERT INTO auth.user_roles(user_id, role_id)
                        SELECT %s, r.id FROM auth.roles r WHERE r.name='RECRUITER'
                        ON CONFLICT(user_id, role_id) DO NOTHING
                    """, (recruiter_id,))

                    industry_name = company.get("industry") or "Sample / Demo Industries"
                    cur.execute("""
                        INSERT INTO company.industries(industry_name, description)
                        VALUES (%s,%s)
                        ON CONFLICT(industry_name) DO NOTHING
                    """, (industry_name, industry_name))
                    cur.execute("SELECT industry_id FROM company.industries WHERE industry_name=%s", (industry_name,))
                    industry_id = cur.fetchone()[0]

                    logo = upload_logo(cloudinary, company_id, company, args.skip_cloudinary)
                    logo_url = logo["secure_url"] if logo else None
                    logo_public_id = logo["public_id"] if logo else None

                    cur.execute("""
                        INSERT INTO company.companies(
                            id,company_name,user_id,verification_status,logo_url,logo_public_id,
                            description,tax_code,website,industry_id,created_at,updated_at,version
                        )
                        VALUES (%s,%s,%s,'VERIFIED',%s,%s,%s,%s,%s,%s,NOW(),NOW(),0)
                        ON CONFLICT(id) DO UPDATE SET
                            company_name=EXCLUDED.company_name,
                            user_id=EXCLUDED.user_id,
                            verification_status='VERIFIED',
                            logo_url=COALESCE(EXCLUDED.logo_url,company.companies.logo_url),
                            logo_public_id=COALESCE(EXCLUDED.logo_public_id,company.companies.logo_public_id),
                            description=EXCLUDED.description,
                            tax_code=EXCLUDED.tax_code,
                            website=EXCLUDED.website,
                            industry_id=EXCLUDED.industry_id,
                            updated_at=NOW()
                        RETURNING id
                    """, (
                        company_id, name, recruiter_id, logo_url, logo_public_id,
                        company["profileSummary"], tax_code(name),
                        company.get("officialWebsite"), industry_id,
                    ))

                    if logo:
                        source = logo["source"]
                        normalized = ASSET_ROOT / "normalized" / f"{source.stem}.png"
                        normalized_path = normalized if normalized.is_file() else None
                        digest = hashlib.sha256(source.read_bytes()).hexdigest()
                        cur.execute("""
                            INSERT INTO company.company_assets(
                                company_id,company_name,asset_kind,source_format,mime_type,
                                original_filename,original_file_path,normalized_file_path,
                                cloudinary_url,cloudinary_public_id,source_url,license,
                                sha256,file_size_bytes,original_width,original_height,
                                normalized_width,normalized_height,is_primary,created_at,updated_at
                            )
                            VALUES (%s,%s,'LOGO',%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,TRUE,NOW(),NOW())
                            ON CONFLICT(sha256) DO UPDATE SET
                                company_id=EXCLUDED.company_id,
                                company_name=EXCLUDED.company_name,
                                cloudinary_url=EXCLUDED.cloudinary_url,
                                cloudinary_public_id=EXCLUDED.cloudinary_public_id,
                                normalized_file_path=EXCLUDED.normalized_file_path,
                                updated_at=NOW()
                        """, (
                            company_id, name, logo["format"], logo["mime"], source.name,
                            f"shared/img/{source.name}",
                            str(normalized_path.relative_to(ROOT)).replace("\\", "/") if normalized_path else None,
                            logo["secure_url"], logo["public_id"],
                            company.get("logoSourceUrl"), "CC0 1.0" if source.suffix.lower() == ".svg" else "User-provided",
                            digest, source.stat().st_size, None, None, 256, 256,
                        ))

                    cur.execute("""
                        INSERT INTO jobs.company_visibility(company_id, eligible, checked_at, valid_until)
                        VALUES (%s,TRUE,NOW(),NOW()+INTERVAL '365 days')
                        ON CONFLICT(company_id) DO UPDATE SET
                            eligible=TRUE,
                            checked_at=NOW(),
                            valid_until=NOW()+INTERVAL '365 days'
                    """, (company_id,))

                    postings = list(company.get("jobPostings", []))
                    postings.extend(company.get("listOnlyPostings", []))
                    for index, posting in enumerate(postings, start=1):
                        title = posting["title"]
                        job_id = deterministic_uuid(namespace_job, f"{name}|{title}|{index}")
                        category_name = infer_category(company, posting)
                        deadline = parse_deadline(posting)
                        location = posting.get("location") or "Việt Nam"
                        summary = posting.get("summary") or f"Vị trí {title} tại {name}"
                        source_url = posting.get("sourceUrl")
                        requirements = f"Nộp hồ sơ và tham gia quy trình tuyển dụng tại {name}."
                        if source_url:
                            requirements += f" Nguồn: {source_url}"

                        cur.execute("""
                            INSERT INTO jobs.job_posts(
                                job_post_id,company_id,created_by,category_id,title,description,
                                requirements,benefits,salary_currency,is_salary_negotiable,
                                location,experience_level,job_type,work_mode,head_count,
                                deadline,post_status,view_count,application_count,published_at,
                                created_at,updated_at,is_deleted,version
                            )
                            VALUES (
                                %s,%s,%s,
                                (SELECT category_id FROM jobs.job_categories WHERE category_name=%s),
                                %s,%s,%s,%s,'VND',TRUE,%s,'MIDDLE','FULL_TIME','HYBRID',1,
                                %s,'ACTIVE',0,0,NOW(),NOW(),NOW(),FALSE,0
                            )
                            ON CONFLICT(job_post_id) DO UPDATE SET
                                company_id=EXCLUDED.company_id,
                                created_by=EXCLUDED.created_by,
                                title=EXCLUDED.title,
                                description=EXCLUDED.description,
                                requirements=EXCLUDED.requirements,
                                location=EXCLUDED.location,
                                deadline=EXCLUDED.deadline,
                                post_status='ACTIVE',
                                published_at=NOW(),
                                updated_at=NOW()
                        """, (
                            job_id, company_id, recruiter_id, category_name,
                            title, summary, requirements,
                            "Được xây dựng từ dữ liệu demo tham khảo.",
                            location, deadline,
                        ))

                        cur.execute("DELETE FROM jobs.job_requirement_skills WHERE job_post_id=%s", (job_id,))
                        for skill_name in infer_skills(company, posting):
                            cur.execute("""
                                INSERT INTO jobs.job_requirement_skills(job_post_id, skill_id)
                                SELECT %s, skill_id FROM jobs.skills WHERE skill_name=%s
                                ON CONFLICT DO NOTHING
                            """, (job_id, skill_name))

                    print(f"Seeded {name}: {len(postings)} public postings")

    print("Neon seed completed")


if __name__ == "__main__":
    main()
