#!/usr/bin/env python3
"""Initialize searchjob_blog collections, JSON Schema validators, and indexes on MongoDB Atlas/local.

Reads connection URI from environment or local .env without printing credentials:
  1. BLOG_MONGO_URI / BLOG_MONGO_URL
  2. Falls back to the Atlas cluster from PROFILE_MONGO_URI / PROFILE_MONGO_URL / NTF_MONGO_URL
     while targeting the 'searchjob_blog' database.

Usage:
  python infrastructure/scripts/cloud/init_cloud_blog_mongo.py
  python infrastructure/scripts/cloud/init_cloud_blog_mongo.py --dry-run
"""

from __future__ import annotations

import argparse
import os
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urlsplit, urlunsplit

from pymongo import ASCENDING, DESCENDING, MongoClient
from pymongo.database import Database
from pymongo.errors import PyMongoError

ROOT_DIR = Path(__file__).resolve().parents[3]
ENV_FILE = ROOT_DIR / ".env"
BLOG_DB_NAME = "searchjob_blog"
MIGRATION_NAME = "V008__blog_schema_and_indexes"

STRING_SCHEMA: dict[str, Any] = {"bsonType": "string"}
DATE_SCHEMA: dict[str, Any] = {"bsonType": "date"}
INT_SCHEMA: dict[str, Any] = {"bsonType": ["int", "long"]}
STATUS_SCHEMA: dict[str, Any] = {"enum": ["DRAFT", "PUBLISHED", "HIDDEN"]}


def load_env_file(path: Path) -> dict[str, str]:
    """Parse key=value pairs from .env without mutating process environment."""
    values: dict[str, str] = {}
    if not path.is_file():
        return values
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip().strip('"').strip("'")
    return values


def resolve_mongo_uri(env: dict[str, str]) -> tuple[str, str]:
    """Resolve MongoDB URI and return (uri, source_key) without exposing credentials."""
    for key in ("BLOG_MONGO_URI", "BLOG_MONGO_URL"):
        candidate = os.environ.get(key) or env.get(key)
        if candidate:
            return candidate, key

    for fallback_key in ("PROFILE_MONGO_URI", "PROFILE_MONGO_URL", "NTF_MONGO_URI", "NTF_MONGO_URL"):
        candidate = os.environ.get(fallback_key) or env.get(fallback_key)
        if candidate:
            parts = urlsplit(candidate)
            rewritten = urlunsplit((parts.scheme, parts.netloc, f"/{BLOG_DB_NAME}", parts.query, parts.fragment))
            return rewritten, f"{fallback_key} (cluster reused for {BLOG_DB_NAME})"

    raise RuntimeError(
        "No MongoDB URI found. Set BLOG_MONGO_URI (or PROFILE_MONGO_URI) in .env or environment."
    )


def build_validators() -> dict[str, dict[str, Any]]:
    """Build JSON Schema validators matching V008__blog_schema_and_indexes.js."""
    audit_fields: dict[str, Any] = {
        "createdBy": STRING_SCHEMA,
        "updatedBy": STRING_SCHEMA,
        "createdAt": DATE_SCHEMA,
        "updatedAt": DATE_SCHEMA,
        "version": {**INT_SCHEMA, "minimum": 0},
    }
    metadata: dict[str, Any] = {
        "_id": STRING_SCHEMA,
        "slug": {**STRING_SCHEMA, "maxLength": 160, "pattern": "^[a-z0-9]+(-[a-z0-9]+)*$"},
        **audit_fields,
    }
    base_required = list(metadata.keys())

    posts_validator = {
        "$jsonSchema": {
            "bsonType": "object",
            "required": [*base_required, "title", "contentMarkdown", "contentHtml", "status", "history"],
            "properties": {
                **metadata,
                "title": {**STRING_SCHEMA, "minLength": 1, "maxLength": 200},
                "excerpt": {**STRING_SCHEMA, "maxLength": 500},
                "contentMarkdown": {**STRING_SCHEMA, "maxLength": 100000},
                "contentHtml": STRING_SCHEMA,
                "categoryId": STRING_SCHEMA,
                "coverImageId": STRING_SCHEMA,
                "firstPublishedAt": DATE_SCHEMA,
                "status": STATUS_SCHEMA,
                "history": {
                    "bsonType": "array",
                    "minItems": 1,
                    "items": {
                        "bsonType": "object",
                        "required": ["action", "actorId", "occurredAt", "version", "toStatus"],
                        "properties": {
                            "action": {"enum": ["CREATED", "UPDATED", "PUBLISHED", "HIDDEN"]},
                            "actorId": STRING_SCHEMA,
                            "occurredAt": DATE_SCHEMA,
                            "version": {**INT_SCHEMA, "minimum": 0},
                            "fromStatus": STATUS_SCHEMA,
                            "toStatus": STATUS_SCHEMA,
                        },
                    },
                },
            },
        }
    }

    categories_validator = {
        "$jsonSchema": {
            "bsonType": "object",
            "required": [*base_required, "name"],
            "properties": {
                **metadata,
                "name": {**STRING_SCHEMA, "minLength": 1, "maxLength": 100},
            },
        }
    }

    media_properties: dict[str, Any] = {
        "_id": STRING_SCHEMA,
        "cloudinaryPublicId": STRING_SCHEMA,
        "secureUrl": {**STRING_SCHEMA, "pattern": "^https://"},
        "format": {"enum": ["jpg", "png", "webp"]},
        "width": {**INT_SCHEMA, "minimum": 1},
        "height": {**INT_SCHEMA, "minimum": 1},
        "uploadedBy": STRING_SCHEMA,
        "createdAt": DATE_SCHEMA,
    }
    media_validator = {
        "$jsonSchema": {
            "bsonType": "object",
            "required": list(media_properties.keys()),
            "properties": media_properties,
        }
    }

    return {
        "posts": posts_validator,
        "categories": categories_validator,
        "media_assets": media_validator,
    }


def ensure_collections(blog_db: Database[Any]) -> None:
    """Create collections or update validators idempotently."""
    existing = set(blog_db.list_collection_names())
    for name, validator in build_validators().items():
        if name not in existing:
            blog_db.create_collection(name, validator=validator)
            print(f"[CREATED] collection '{BLOG_DB_NAME}.{name}' with validator")
        else:
            result = blog_db.command({"collMod": name, "validator": validator})
            if result.get("ok") != 1:
                raise RuntimeError(f"Failed to update validator for {name}")
            print(f"[UPDATED] validator on existing collection '{BLOG_DB_NAME}.{name}'")


def ensure_indexes(blog_db: Database[Any]) -> None:
    """Create all blog indexes idempotently."""
    blog_db["posts"].create_index([("slug", ASCENDING)], name="blog_post_slug_unique", unique=True)
    blog_db["posts"].create_index(
        [("status", ASCENDING), ("firstPublishedAt", DESCENDING), ("_id", DESCENDING)],
        name="blog_public_posts",
    )
    blog_db["posts"].create_index(
        [("categoryId", ASCENDING), ("status", ASCENDING), ("firstPublishedAt", DESCENDING), ("_id", DESCENDING)],
        name="blog_public_posts_by_category",
    )
    blog_db["posts"].create_index(
        [("updatedAt", DESCENDING), ("_id", DESCENDING)],
        name="blog_admin_posts",
    )
    blog_db["posts"].create_index(
        [("status", ASCENDING), ("updatedAt", DESCENDING), ("_id", DESCENDING)],
        name="blog_admin_posts_by_status",
    )
    blog_db["categories"].create_index([("slug", ASCENDING)], name="blog_category_slug_unique", unique=True)
    blog_db["media_assets"].create_index(
        [("cloudinaryPublicId", ASCENDING)], name="blog_cloudinary_asset_unique", unique=True
    )
    print("[OK] Ensured 7 indexes across posts, categories, media_assets")


def record_migration_ledger(client: MongoClient[Any]) -> None:
    """Record V008 in searchjob_migrations.schema_migrations if authorized."""
    try:
        ledger = client["searchjob_migrations"]["schema_migrations"]
        ledger.update_one(
            {"_id": MIGRATION_NAME},
            {"$setOnInsert": {"appliedAt": datetime.now(timezone.utc)}},
            upsert=True,
        )
        print(f"[OK] Recorded '{MIGRATION_NAME}' in searchjob_migrations.schema_migrations")
    except PyMongoError as exc:
        # Atlas users scoped strictly to searchjob_blog may not have write access to searchjob_migrations.
        print(f"[WARN] Skipped recording ledger in searchjob_migrations ({exc.__class__.__name__})")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Initialize searchjob_blog schema & indexes on MongoDB.")
    parser.add_argument("--dry-run", action="store_true", help="Verify URI source without connecting to MongoDB.")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    env = load_env_file(ENV_FILE)
    uri, source = resolve_mongo_uri(env)
    print(f"[INFO] Resolved MongoDB connection from {source}")

    if args.dry_run:
        print("[DRY-RUN] Would initialize collections (posts, categories, media_assets) and 7 indexes.")
        return 0

    with MongoClient(uri, serverSelectionTimeoutMS=15_000) as client:
        client.admin.command("ping")
        blog_db = client[BLOG_DB_NAME]
        ensure_collections(blog_db)
        ensure_indexes(blog_db)
        record_migration_ledger(client)

    print(f"[DONE] {BLOG_DB_NAME} is ready.")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # noqa: BLE001
        print(f"[ERROR] {exc}", file=sys.stderr)
        raise SystemExit(1)
