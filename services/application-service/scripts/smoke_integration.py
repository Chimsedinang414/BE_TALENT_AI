"""Smoke against running local QA services and real Cloudinary (creates an application).

Required environment variables:
  APP_SMOKE_CANDIDATE_TOKEN, APP_SMOKE_RECRUITER_TOKEN (access JWTs, no Bearer prefix)
  APP_SMOKE_JOB_ID, APP_SMOKE_RESUME_ID (candidate-owned CV from Profile)
Optional: APP_SMOKE_BASE_URL (default http://localhost:3005).

Requires an accepting job, working Job gRPC, Profile, Company and Cloudinary.
Use disposable QA data: submitting consumes the candidate/job pair permanently,
even after withdrawal. The application is withdrawn in finally where possible.
The original Profile CV is never deleted. URLs/tokens are never printed.
"""
import json
import os
import uuid
from urllib.error import HTTPError
from urllib.parse import urlparse
from urllib.request import Request, urlopen


def required(name):
    value = os.environ.get(name, "").strip()
    if not value:
        raise ValueError(f"Set {name} for the local QA smoke")
    return value


def request(base, method, path, token, body=None, expected=200):
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    payload = None if body is None else json.dumps(body).encode()
    req = Request(base + path, data=payload, headers=headers, method=method)
    try:
        with urlopen(req, timeout=30) as response:
            status, data = response.status, json.load(response)
    except HTTPError as error:
        status = error.code
        try:
            data = json.load(error)
        except (ValueError, UnicodeError):
            data = {}
    if status != expected:
        code = data.get("error", {}).get("code", "unknown")
        raise RuntimeError(f"{method} {path}: HTTP {status}, code {code}; expected {expected}")
    return data


def main():
    base = os.environ.get("APP_SMOKE_BASE_URL", "http://localhost:3005").rstrip("/")
    parsed = urlparse(base)
    if parsed.hostname not in {"localhost", "127.0.0.1", "::1"} or parsed.scheme not in {"http", "https"}:
        raise ValueError("This script only targets a local QA application service")
    candidate = required("APP_SMOKE_CANDIDATE_TOKEN")
    recruiter = required("APP_SMOKE_RECRUITER_TOKEN")
    body = {"jobId": str(uuid.UUID(required("APP_SMOKE_JOB_ID"))),
            "resumeId": str(uuid.UUID(required("APP_SMOKE_RESUME_ID"))),
            "coverLetter": "Cloudinary QA smoke"}
    app = request(base, "POST", "/api/v1/applications", candidate, body, 201)["data"]
    path = "/api/v1/applications/" + app["id"]
    try:
        assert app["status"] == "submitted"
        for token in (candidate, recruiter):
            request(base, "GET", path, token)
            download = request(base, "GET", path + "/resume", token)["data"]
            url = urlparse(download["url"])
            assert url.scheme == "https" and url.hostname == "api.cloudinary.com"
            assert "/raw/download" in url.path and "signature=" in url.query
            with urlopen(download["url"], timeout=30) as response:
                content = response.read(5 * 1024 * 1024 + 1)
                assert len(content) == app["resumeSizeBytes"]
        duplicate = request(base, "POST", "/api/v1/applications", candidate, body, 409)
        assert duplicate["error"]["code"] == "ALREADY_APPLIED"
    finally:
        latest = request(base, "GET", path, candidate)["data"]
        request(base, "POST", path + "/withdraw", candidate,
                {"version": latest["version"], "reason": "Cloudinary QA smoke cleanup"})
    print("PASS: submit, authorized detail/download, real Cloudinary bytes, duplicate rejection, withdrawal")


if __name__ == "__main__":
    main()
