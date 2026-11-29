"""Check the real admin chain without printing passwords, cookies or tokens.

Requires the standalone admin stack and the frontend. --write-test exercises
CRUD on one uniquely named job position and deletes only that new position.
"""
import argparse
import http.cookiejar
import json
from pathlib import Path
import urllib.error
import urllib.request
import urllib.parse
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gateway", default="http://localhost:8000")
    parser.add_argument("--frontend", default="http://localhost:3000")
    parser.add_argument("--write-test", action="store_true")
    args = parser.parse_args()
    settings = {}
    for line in (Path(__file__).resolve().parents[1] / ".env.admin.local").read_text(encoding="utf-8-sig").splitlines():
        if line and not line.startswith("#") and "=" in line:
            key, value = line.split("=", 1)
            settings[key] = value
    credentials = {"email": settings["ADMIN_DEV_EMAIL"], "password": settings["ADMIN_DEV_PASSWORD"]}
    client = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

    def call(label, url, expected=200, method="GET", data=None, headers=None):
        request_headers = {"Accept": "application/json", **(headers or {})}
        payload = None
        if data is not None:
            payload = json.dumps(data).encode()
            request_headers["Content-Type"] = "application/json"
        request = urllib.request.Request(url, data=payload, headers=request_headers, method=method)
        try:
            with client.open(request, timeout=180) as response:
                status, body = response.status, response.read()
        except urllib.error.HTTPError as error:
            status, body = error.code, error.read()
        print(f"{label}: HTTP {status}", flush=True)
        if status != expected:
            # Print only the error code, never a full response/session payload.
            try:
                error = json.loads(body)
                print("  code=" + str(error.get("error", {}).get("code", error.get("code", "unknown"))), flush=True)
            except (ValueError, AttributeError):
                pass
            raise RuntimeError(f"{label}: expected HTTP {expected}")
        return json.loads(body) if body else None

    gateway = args.gateway.rstrip("/")
    frontend = args.frontend.rstrip("/")
    call("Gateway health", gateway + "/health")
    login = call("Backend admin login", gateway + "/api/v1/auth/login", method="POST", data=credentials)
    auth = {"Authorization": "Bearer " + login["data"]["tokens"]["accessToken"]}
    frontend_logged_in = False
    try:
        call("Admin authorization", gateway + "/api/v1/auth/admin-dashboard", headers=auth)
        for path in ("admin/companies?page=0&size=1", "admin/reports?page=0&size=1", "admin/audit-logs?page=0&size=1", "admin/job-categories?page=0&size=1", "admin/orders/statistics"):
            call("Backend " + path.split("?")[0], gateway + "/api/v1/" + path, headers=auth)
        session = call("Frontend admin login", frontend + "/api/bff/auth/login", method="POST", data={**credentials, "role": "admin"}, headers={"Origin": frontend})
        frontend_logged_in = True
        if session["user"]["role"] != "admin":
            raise RuntimeError("Frontend did not establish an admin session")
        for path in ("me", "admin/companies?page=1&pageSize=1", "admin/catalog/positions?page=1&pageSize=1", "admin/catalog/industries", "admin/stats/overview", "admin/activity-logs?page=1&pageSize=1"):
            call("BFF " + path.split("?")[0], frontend + "/api/bff/" + path)
        if args.write_test:
            csrf = call("CSRF token", frontend + "/api/bff/auth/csrf")["csrfToken"]
            mutation_headers = {"Origin": frontend, "x-csrf-token": csrf}
            root = frontend + "/api/bff/admin/catalog/positions"
            value = {"name": "Integration " + uuid.uuid4().hex[:12], "description": "Temporary integration check", "isActive": True}
            created = call("Create test position", root, 201, "POST", value, mutation_headers)
            item_url = root + "/" + str(created["id"])
            try:
                listing = call("Read persisted position from list", root + "?" + urllib.parse.urlencode({"q": value["name"], "pageSize": 20}))
                if not any(str(item["id"]) == str(created["id"]) for item in listing["items"]):
                    raise RuntimeError("Created position was not persisted")
                call("Reject unsupported item GET", item_url, 405)
                call("Reject mutation without CSRF", item_url, 403, "PUT", value)
                call("Update test position", item_url, method="PUT", data={**value, "name": value["name"] + " updated"}, headers=mutation_headers)
            finally:
                call("Delete only the test position", item_url, 204, "DELETE", headers=mutation_headers)
            call("Confirm test position was removed", gateway + "/api/v1/admin/job-categories/" + str(created["id"]), 404, headers=auth)
    finally:
        if frontend_logged_in:
            try:
                csrf = call("Logout CSRF", frontend + "/api/bff/auth/csrf")["csrfToken"]
                call("Frontend logout", frontend + "/api/bff/auth/logout", 204, "POST", {}, {"Origin": frontend, "x-csrf-token": csrf})
            except (RuntimeError, urllib.error.URLError):
                print("Frontend session cleanup could not finish.")
        # Revoke the independent gateway session too.
        try:
            call("Backend logout", gateway + "/api/v1/auth/logout", method="POST", data={"refreshToken": login["data"]["tokens"]["refreshToken"]}, headers=auth)
        except RuntimeError:
            pass
    print("Admin integration checks passed.")


if __name__ == "__main__":
    main()
