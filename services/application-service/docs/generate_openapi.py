"""Generate Application OpenAPI; --merge-root adds only Application operations/schemas.

Run from any directory with Python + PyYAML. Root contracts/openapi.yaml is canonical.
Existing Job operation/schema objects are preserved; no database/network operations.
"""
from pathlib import Path
import argparse
import json
import yaml

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]

def ref(name): return {"$ref": "#/components/schemas/" + name}
def text(**kw): return {"type": "string", **kw}
def obj(properties, required=None):
    return {"type": "object", "properties": properties, **({"required": required} if required else {})}
def array(items): return {"type": "array", "items": items}
uuid = text(format="uuid")
instant = text(format="date-time")
integer = {"type": "integer", "format": "int64"}
status = text(enum=["submitted", "reviewing", "shortlisted", "interview_scheduled", "offered", "rejected", "withdrawn", "hired"])
schemas = {
    "AppStatus": status,
    "AppSubmit": obj({"jobId": uuid, "resumeId": uuid, "coverLetter": text(maxLength=10000, nullable=True)}, ["jobId", "resumeId"]),
    "AppWithdraw": obj({"version": {**integer, "minimum": 0}, "reason": text(maxLength=2000, nullable=True)}, ["version"]),
    "AppUpdateStatus": obj({"status": ref("AppStatus"), "version": {**integer, "minimum": 0}, "note": text(maxLength=2000, nullable=True)}, ["status", "version"]),
    "AppJobSnapshot": obj({"jobId": uuid, "title": text(), "companyId": uuid, "companyName": text(), "location": text(),
                          "employmentType": text(), "experienceLevel": text(), "requiredSkills": array(text()), "snapshotAt": instant}),
    "AppCandidateSnapshot": obj({"userId": uuid, "fullName": text(), "email": text(format="email"),
                                "phone": text(nullable=True), "headline": text(nullable=True),
                                "avatarUrl": text(format="uri", nullable=True, description="Avatar captured when the application was submitted; null for older applications without a captured avatar"),
                                "skills": array(text()),
                                "yearsOfExperience": {**integer, "nullable": True}, "snapshotAt": instant}),
    "AppApplication": obj({"id": uuid, "jobId": uuid, "companyId": uuid, "applicantId": uuid, "resumeId": uuid,
                           "resumeFileName": text(), "resumeContentType": text(), "resumeSizeBytes": integer, "resumeVersion": integer,
                           "jobSnapshot": ref("AppJobSnapshot"), "applicantSnapshot": ref("AppCandidateSnapshot"),
                           "coverLetter": text(nullable=True), "status": ref("AppStatus"), "createdAt": instant, "updatedAt": instant, "version": integer},
                          ["id", "jobId", "companyId", "applicantId", "resumeId", "status", "version", "jobSnapshot", "applicantSnapshot"]),
    "AppPage": obj({"items": array(ref("AppApplication")), "page": integer, "size": integer, "totalElements": integer, "totalPages": integer}),
    "AppHistory": obj({"id": uuid, "previousStatus": text(nullable=True), "newStatus": text(), "changedBy": uuid,
                       "note": text(nullable=True), "createdAt": instant, "applicationVersion": integer}),
    "AppDownload": obj({"url": text(format="uri", description="Private signed download URL valid for five minutes; do not persist or log"), "expiresAt": instant}, ["url", "expiresAt"]),
    "AppRecruiterSummary": obj({"totalApplications": {**integer, "minimum": 0}, "reviewing": {**integer, "minimum": 0},
                                "hired": {**integer, "minimum": 0}, "rejected": {**integer, "minimum": 0}},
                               ["totalApplications", "reviewing", "hired", "rejected"]),
    "AppApplicationCountBucket": obj({"date": text(format="date"), "count": {**integer, "minimum": 0}}, ["date", "count"]),
    "AppRecruiterTrends": obj({"period": text(enum=["1m", "2m", "3m", "6m", "1y", "all"]),
                               "interval": text(enum=["day", "month"]), "timezone": text(enum=["Asia/Ho_Chi_Minh"]),
                               "from": instant, "to": instant, "totalApplications": {**integer, "minimum": 0},
                               "buckets": array(ref("AppApplicationCountBucket"))},
                              ["period", "interval", "timezone", "from", "to", "totalApplications", "buckets"]),
    "AppError": obj({"error": obj({"code": text(), "message": text(), "timestamp": instant,
                "fieldErrors": array(obj({"field": text(), "code": text(), "message": text()}))}, ["code", "message", "timestamp", "fieldErrors"])}, ["error"]),
}

def envelope(data): return obj({"success": {"type": "boolean", "enum": [True]}, "data": data}, ["success", "data"])
def response(data, description="Success"):
    return {"description": description, "content": {"application/json": {"schema": data}}}
def parameter(name, where, schema, required=False): return {"name": name, "in": where, "required": required, "schema": schema}
correlation = parameter("X-Correlation-ID", "header", uuid)
pagination = [parameter("page", "query", {"type": "integer", "minimum": 0, "maximum": 10000, "default": 0}),
              parameter("size", "query", {"type": "integer", "minimum": 1, "maximum": 100, "default": 20}),
              parameter("status", "query", ref("AppStatus"))]
def operation(name, summary, role, data, body=None, parameters=None, created=False):
    op = {"operationId": name, "summary": summary, "tags": ["Applications"],
          "description": role, "security": [{"bearerAuth": []}],
          "parameters": parameters or [],
          "responses": {"201" if created else "200": response(envelope(data))}}
    for code, description in {"400": "VALIDATION_FAILED, JOB_CLOSED or PROFILE_INCOMPLETE", "401": "Missing/invalid/expired access token",
                              "403": "Missing role or application permission", "404": "Missing or foreign-owned resource",
                              "409": "ALREADY_APPLIED, STALE_VERSION, INVALID_TRANSITION or CONFLICT", "503": "Dependency unavailable"}.items():
        op["responses"][code] = response(ref("AppError"), description)
    if created: op["responses"]["201"]["headers"] = {"Location": {"schema": text(), "description": "Application detail route"}}
    if body: op["requestBody"] = {"required": True, "content": {"application/json": {"schema": body}}}
    return op

def dashboard_operation(*args, **kwargs):
    op = operation(*args, **kwargs)
    op["responses"].pop("409")
    op["responses"]["400"]["description"] = "VALIDATION_FAILED: invalid period"
    op["responses"]["404"]["description"] = "COMPANY_NOT_FOUND: recruiter has no company"
    op["responses"]["503"]["description"] = "Company Service or Elasticsearch unavailable"
    return op

paths = {
    "/api/v1/recruiter/dashboard/summary": {"get": dashboard_operation("getRecruiterDashboardSummary", "Count applications across own company",
        "RECRUITER + application:read or application:*. Company resolved server-side from caller token. All-time total includes every current status, including withdrawn; reviewing/hired/rejected count only that exact current status. Elasticsearch read model is eventually consistent through CDC.", ref("AppRecruiterSummary"))},
    "/api/v1/recruiter/dashboard/application-trends": {"get": dashboard_operation("getRecruiterApplicationTrends", "Count submissions over time across own company",
        "RECRUITER + application:read or application:*. Filter by createdAt regardless of current status, including withdrawn. Asia/Ho_Chi_Minh calendar periods include current month and N-1 preceding months through request time. from inclusive, to exclusive. 1m groups by day; other periods group by month. all starts at first application month, or current month if empty. Missing buckets return zero, including current day/month. Company resolved server-side; Elasticsearch read model has CDC delay.", ref("AppRecruiterTrends"),
        parameters=[parameter("period", "query", text(enum=["1m", "2m", "3m", "6m", "1y", "all"], default="6m"))])},
    "/api/v1/applications": {
        "post": operation("submitApplication", "Submit with a selected CV version", "CANDIDATE + application:create; one application per candidate/job, including withdrawn applications.", ref("AppApplication"), ref("AppSubmit"), [correlation], True),
        "get": operation("listCandidateApplications", "List own applications", "CANDIDATE + application:read; newest first, id tie-breaker.", ref("AppPage"), parameters=pagination)},
    "/api/v1/applications/{id}": {"get": operation("getApplication", "Read an application", "Owner CANDIDATE or owning-company RECRUITER + application:read.", ref("AppApplication"), parameters=[parameter("id", "path", uuid, True)])},
    "/api/v1/applications/{id}/history": {"get": operation("getApplicationHistory", "Read status audit history", "Same ownership and permission as application detail. Notes are visible to the candidate.", array(ref("AppHistory")), parameters=[parameter("id", "path", uuid, True)])},
    "/api/v1/applications/{id}/resume": {"get": operation("getApplicationResume", "Get a signed CV snapshot download URL", "Same ownership and permission as application detail. Original CV deletion does not remove the stored snapshot.", ref("AppDownload"), parameters=[parameter("id", "path", uuid, True)])},
    "/api/v1/applications/{id}/withdraw": {"post": operation("withdrawApplication", "Withdraw an application", "Owner CANDIDATE + application:delete; withdrawn repeat returns current state without a second event. Hired/rejected cannot be withdrawn.", ref("AppApplication"), ref("AppWithdraw"), [parameter("id", "path", uuid, True), correlation])},
    "/api/v1/recruiter/jobs/{id}/applications": {"get": operation("listJobApplications", "List applications for an owned job", "Owning-company RECRUITER + application:read. Job id is a job UUID. Historical applications remain readable after job deletion.", ref("AppPage"), parameters=[parameter("id", "path", uuid, True)] + pagination)},
    "/api/v1/applications/{id}/status": {"patch": operation("updateApplicationStatus", "Advance recruiter status", "Owning-company RECRUITER + application:update. submitted -> reviewing -> shortlisted -> interview_scheduled -> offered -> hired; rejection allowed from every nonterminal stage. Version required.", ref("AppApplication"), ref("AppUpdateStatus"), [parameter("id", "path", uuid, True), correlation])},
}
contract = {"openapi": "3.0.3", "info": {"title": "Application Service REST API", "version": "0.1.0",
            "description": "Application REST, private immutable CV copies, optimistic lifecycle audit and durable outbox. Kafka publisher is not yet implemented."},
            "servers": [{"url": "http://localhost:3005"}], "paths": paths,
            "components": {"securitySchemes": {"bearerAuth": {"type": "http", "scheme": "bearer", "bearerFormat": "JWT"}}, "schemas": schemas}}

def yaml_lines(value, depth=0):
    indent = " " * depth
    if isinstance(value, dict):
        for key, child in value.items():
            prefix = indent + json.dumps(str(key), ensure_ascii=False) + ":"
            if isinstance(child, (dict, list)) and child:
                yield prefix; yield from yaml_lines(child, depth + 2)
            else: yield prefix + " " + json.dumps(child, ensure_ascii=False)
    elif isinstance(value, list):
        for child in value:
            if isinstance(child, (dict, list)) and child:
                yield indent + "-"; yield from yaml_lines(child, depth + 2)
            else: yield indent + "- " + json.dumps(child, ensure_ascii=False)

def validate(document):
    operation_ids = []
    def walk(value):
        if isinstance(value, dict):
            if "$ref" in value:
                target = document
                for part in value["$ref"].removeprefix("#/").split("/"): target = target[part]
            if "operationId" in value: operation_ids.append(value["operationId"])
            for child in value.values(): walk(child)
        elif isinstance(value, list):
            for child in value: walk(child)
    walk(document)
    assert len(operation_ids) == len(set(operation_ids)), "Duplicate operationId"
    return len(operation_ids)

if __name__ == "__main__":
    parser = argparse.ArgumentParser(); parser.add_argument("--merge-root", action="store_true"); args = parser.parse_args()
    count = validate(contract)
    (HERE / "openapi.yaml").write_text("\n".join(yaml_lines(contract)) + "\n", encoding="utf-8")
    print(f"Application contract: {count} operations, local refs valid")
    dashboard = {**contract, "info": {"title": "Recruiter Dashboard Statistics API", "version": "1.0.0"},
                 "paths": {path: value for path, value in paths.items() if path.startswith("/api/v1/recruiter/dashboard/")},
                 "components": {"securitySchemes": contract["components"]["securitySchemes"],
                                "schemas": {name: schemas[name] for name in
                                            ("AppRecruiterSummary", "AppRecruiterTrends", "AppApplicationCountBucket", "AppError")}}}
    validate(dashboard)
    (ROOT / "contracts/recruiter-dashboard.openapi.yaml").write_text("\n".join(yaml_lines(dashboard)) + "\n", encoding="utf-8")
    if args.merge_root:
        destination = ROOT / "contracts/openapi.yaml"
        root = yaml.safe_load(destination.read_text(encoding="utf-8"))
        prior = json.loads(json.dumps(root))
        root["paths"].update(paths); root["components"]["schemas"].update(schemas)
        root["info"].update(title="Talent AI Backend REST API", version="0.3.0",
            description="Job Posting and Application REST contracts. Payment/quota is deferred. Job gRPC is defined separately in shared/proto/job_service.proto. Kafka publishers are pending.")
        # Verify that merging has not silently changed any existing non-Application operation.
        for path, value in prior["paths"].items():
            if path not in paths: assert root["paths"][path] == value
        total = validate(root)
        destination.write_text("\n".join(yaml_lines(root)) + "\n", encoding="utf-8")
        print(f"Root contract: {total} operations, local refs valid")
