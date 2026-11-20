#!/usr/bin/env python3
import argparse
import json
import os
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
DATA_PATH = ROOT / "shared" / "img" / "company-data.json"
SEED_SQL_PATH = ROOT / "shared" / "img" / "company-assets.seed.sql"


def request_json(method, url, token=None, body=None, files=None):
    headers = {}
    data = None
    if token:
        headers["Authorization"] = f"Bearer {token}"

    if files:
        boundary = "----TalentAISeedBoundary"
        headers["Content-Type"] = f"multipart/form-data; boundary={boundary}"
        chunks = [
            f"--{boundary}\r\n".encode(),
            f'Content-Disposition: form-data; name="file"; filename="{files["filename"]}"\r\n'.encode(),
            f'Content-Type: {files["mime"]}\r\n\r\n'.encode(),
            files["data"],
            f"\r\n--{boundary}--\r\n".encode(),
        ]
        data = b"".join(chunks)
    elif body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode("utf-8")

    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            payload = response.read()
            return json.loads(payload) if payload else {}
    except urllib.error.HTTPError as exc:
        payload = exc.read().decode("utf-8", "replace")
        raise RuntimeError(f"{method} {url} -> HTTP {exc.code}: {payload}") from exc


def unwrap(response):
    return response.get("data", response)


def register_or_login(base_url, email, password, display_name, role):
    try:
        response = request_json(
            "POST",
            f"{base_url}/api/v1/auth/register",
            body={
                "email": email,
                "password": password,
                "displayName": display_name,
                "role": role,
            },
        )
    except RuntimeError as exc:
        if "409" not in str(exc):
            raise
        response = request_json(
            "POST",
            f"{base_url}/api/v1/auth/login",
            body={"email": email, "password": password},
        )
    data = unwrap(response)
    token = data["tokens"]["accessToken"]
    user_id = data["user"]["id"]
    return token, user_id


def demo_tax_code(company_name):
    slug = "".join(ch.lower() if ch.isalnum() else "-" for ch in company_name)
    slug = "-".join(part for part in slug.split("-") if part)
    short = slug[:28].upper()
    return f"DEMO-{short}"


def seed_company(base_url, company, password, upload_logo):
    slug = "".join(ch.lower() if ch.isalnum() else "-" for ch in company["name"])
    slug = "-".join(part for part in slug.split("-") if part)
    email = f"demo.{slug}@talentai.local"
    token, user_id = register_or_login(
        base_url, email, password, f"{company['name']} Demo Recruiter", "RECRUITER"
    )

    response = request_json(
        "PUT",
        f"{base_url}/api/v1/recruiter/company",
        token=token,
        body={
            "name": company["name"],
            "description": company["profileSummary"],
            "taxCode": demo_tax_code(company["name"]),
            "website": company["officialWebsite"],
        },
    )
    company_payload = unwrap(response)
    company_id = company_payload["id"]

    filename = company.get("localLogoFile")
    if upload_logo and filename:
        source = ROOT / "shared" / "img" / filename
        suffix = source.suffix.lower()
        if suffix == ".webp" or suffix == ".png":
            mime = "image/webp" if suffix == ".webp" else "image/png"
            request_json(
                "POST",
                f"{base_url}/api/v1/recruiter/company/logo",
                token=token,
                files={"filename": source.name, "mime": mime, "data": source.read_bytes()},
            )

    print(f"seeded company: {company['name']} ({company_id}) recruiter={email}")
    return token, company_id


def verify_company(base_url, admin_token, company_id, company_name):
    response = request_json(
        "PATCH",
        f"{base_url}/api/v1/admin/companies/{company_id}/verification",
        token=admin_token,
        body={"status": "VERIFIED"},
    )
    print(f"verified company: {company_name}")
    return unwrap(response)


def login(base_url, email, password):
    response = request_json(
        "POST",
        f"{base_url}/api/v1/auth/login",
        body={"email": email, "password": password},
    )
    data = unwrap(response)
    return data["tokens"]["accessToken"]


def seed_assets(database_url):
    if not database_url:
        print("asset SQL not executed: set COMPANY_PG_DSN to execute company-assets.seed.sql")
        return
    subprocess.run(
        ["psql", database_url, "-v", "ON_ERROR_STOP=1", "-f", str(SEED_SQL_PATH)],
        check=True,
    )
    print("seeded company_assets metadata")


def main():
    parser = argparse.ArgumentParser(
        description="Seed demo recruiter accounts and companies through the public APIs."
    )
    parser.add_argument("--base-url", default=os.getenv("SEED_BASE_URL", "http://localhost:8000"))
    parser.add_argument("--password", default=os.getenv("SEED_RECRUITER_PASSWORD", "DemoPass123"))
    parser.add_argument("--admin-email", default=os.getenv("SEED_ADMIN_EMAIL"))
    parser.add_argument("--admin-password", default=os.getenv("SEED_ADMIN_PASSWORD"))
    parser.add_argument("--database-url", default=os.getenv("COMPANY_PG_DSN"))
    parser.add_argument("--skip-logo-upload", action="store_true")
    parser.add_argument("--only", nargs="*")
    args = parser.parse_args()

    data = json.loads(DATA_PATH.read_text(encoding="utf-8"))
    companies = data["companies"]
    if args.only:
        allowed = {name.lower() for name in args.only}
        companies = [company for company in companies if company["name"].lower() in allowed]

    admin_token = None
    if args.admin_email and args.admin_password:
        admin_token = login(
            args.base_url.rstrip("/"), args.admin_email, args.admin_password
        )
    elif not args.only:
        print("warning: no admin credentials; companies remain UNVERIFIED")

    for company in companies:
        _, company_id = seed_company(
            args.base_url.rstrip("/"), company, args.password, not args.skip_logo_upload
        )
        if admin_token:
            verify_company(args.base_url.rstrip("/"), admin_token, company_id, company["name"])

    seed_assets(args.database_url)


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"seed failed: {exc}", file=sys.stderr)
        raise
