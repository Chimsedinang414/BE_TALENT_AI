"""Generate the service copy of the REST contract without third-party dependencies.

The repository root contracts/openapi.yaml remains the canonical published copy.
"""
from pathlib import Path
import json

ROOT = Path(__file__).resolve().parent


def ref(name):
    return {"$ref": "#/components/schemas/" + name}


def scalar(kind, **kwargs):
    return {"type": kind, **kwargs}


def integer(**kwargs):
    return scalar("integer", format="int64", **kwargs)


def text(**kwargs):
    return scalar("string", **kwargs)


def obj(properties, required=None, **kwargs):
    return {"type": "object", **({"required": required} if required else {}), "properties": properties, **kwargs}


def array(items, **kwargs):
    return scalar("array", items=items, **kwargs)


uuid = text(format="uuid")
instant = text(format="date-time")
statuses = ["DRAFT", "ACTIVE", "PAUSED", "CLOSED", "EXPIRED"]
experience = ["INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR", "EXPERT"]
job_types = ["FULL_TIME", "PART_TIME", "CONTRACT", "INTERNSHIP", "FREELANCE"]
work_modes = ["ONSITE", "HYBRID", "REMOTE"]

creation = {
    "title": text(nullable=True, maxLength=200),
    "description": text(nullable=True, maxLength=50000),
    "requirements": text(nullable=True, maxLength=50000),
    "benefits": text(nullable=True, maxLength=50000),
    "categoryId": integer(nullable=True, minimum=1),
    "skillIds": array(integer(minimum=1), uniqueItems=True, maxItems=100, default=[]),
    "salaryMin": integer(nullable=True, minimum=0),
    "salaryMax": integer(nullable=True, minimum=0),
    "salaryCurrency": text(pattern="^[A-Z]{3}$", default="VND"),
    "isSalaryNegotiable": scalar("boolean", default=False),
    "location": text(nullable=True, maxLength=500),
    "locations": array(ref("JobLocationRequest"), nullable=True, maxItems=20, description=(
        "Omitted/null preserves structured addresses on PUT; [] clears them. A nonempty list replaces them and "
        "generates legacy location display text, ignoring the supplied location. IDs belong to Job Service. "
        "provinceId includes cities at province level. Ward may belong directly to province.")),
    "experienceLevel": text(nullable=True, enum=experience),
    "jobType": text(nullable=True, enum=job_types),
    "workMode": text(nullable=True, enum=work_modes),
    "headCount": scalar("integer", format="int32", nullable=True, minimum=1),
    "deadline": text(nullable=True, format="date-time"),
}
summary = {
    "jobPostId": uuid, "companyId": uuid, "categoryId": integer(), "title": text(),
    "location": text(), "locations": array(ref("JobLocation")), "salaryMin": integer(nullable=True), "salaryMax": integer(nullable=True),
    "salaryCurrency": text(), "isSalaryNegotiable": scalar("boolean"),
    "experienceLevel": text(enum=experience), "jobType": text(enum=job_types), "workMode": text(enum=work_modes),
    "deadline": instant, "publishedAt": instant,
}
recruiter_detail = {**creation, "jobPostId": uuid, "companyId": uuid, "status": text(enum=statuses),
                    "createdAt": instant, "updatedAt": instant, "version": integer(minimum=0),
                    "publishedAt": text(format="date-time", nullable=True), "closedAt": text(format="date-time", nullable=True),
                    "closeReason": text(nullable=True, maxLength=500)}
recruiter_detail["location"] = text(nullable=True)
recruiter_detail["locations"] = array(ref("JobLocation"))
public_detail = {**summary, "description": text(), "requirements": text(), "benefits": text(nullable=True),
                 "skills": array(ref("Skill")), "headCount": integer(minimum=1)}

schemas = {
    "JobLocationRequest": obj({
        "provinceId": integer(minimum=1),
        "wardId": integer(nullable=True, minimum=1), "addressLine": text(nullable=True, maxLength=500),
    }, ["provinceId"], description="IDs must exist, have the correct type and form a valid parent-child chain."),
    "JobLocation": obj({
        "provinceId": integer(), "wardId": integer(nullable=True),
        "addressLine": text(nullable=True),
    }, ["provinceId"], description="Structured job address. Legacy jobs have an empty locations array."),
    "AdministrativeLocation": obj({
        "id": integer(), "code": text(), "name": text(), "type": text(enum=["PROVINCE", "WARD"]),
        "parentId": integer(nullable=True),
    }, ["id", "code", "name", "type", "parentId"]),
    "JobPostCreationRequest": obj(creation, description=(
        "Draft content may be omitted. Explicit null is rejected for skillIds, salaryCurrency and isSalaryNegotiable. "
        "salaryMin must not exceed salaryMax. Category and skills must exist. Deadline, if provided, must be in the future. "
        "Unknown fields including companyId, status, counters and audit fields are ignored.")),
    "JobPostUpdateRequest": {"allOf": [ref("JobPostCreationRequest"), obj({"version": integer(minimum=0)}, ["version"])],
                             "description": "PUT replaces content and skills. Omitted content resets to null/default, except omitted/null locations preserves existing structured addresses and their display text. Send locations: [] to clear them and use supplied legacy location. ACTIVE content must satisfy publish validation."},
    "JobCommandRequest": obj({"version": integer(minimum=0), "reason": text(nullable=True, maxLength=500)}, ["version"],
                             description="reason is used only by close; a blank or omitted reason becomes closed_by_recruiter."),
    "JobPostResponse": obj(recruiter_detail, ["jobPostId", "companyId", "status", "skillIds", "version", "createdAt", "updatedAt"],
                           description="Recruiter response. Status is effective EXPIRED at deadline even if the expiration worker has not run yet."),
    "JobSummary": obj(summary, list(summary)),
    "PublicJobDetail": obj(public_detail, list(public_detail)),
    "Skill": obj({"skillId": integer(), "skillName": text()}, ["skillId", "skillName"]),
    "Category": obj({"categoryId": integer(), "categoryName": text(), "description": text(nullable=True)}, ["categoryId", "categoryName"]),
    "SavedJobRequest": obj({"jobPostId": uuid}, ["jobPostId"]),
    "SavedResult": obj({"jobPostId": uuid, "saved": scalar("boolean", enum=[True])}, ["jobPostId", "saved"]),
    "SavedItem": obj({"job": ref("JobSummary"), "savedAt": instant}, ["job", "savedAt"]),
    "ErrorResponse": obj({"error": obj({
        "code": text(enum=["VALIDATION_FAILED", "UNAUTHORIZED", "INVALID_TOKEN", "FORBIDDEN", "COMPANY_NOT_FOUND",
                           "COMPANY_UNAVAILABLE", "COMPANY_NOT_VERIFIED", "JOB_NOT_FOUND", "STALE_VERSION", "INVALID_JOB_TRANSITION", "CONFLICT"]),
        "message": text(), "timestamp": instant,
        "fieldErrors": array(obj({"field": text(), "code": text(), "message": text()}, ["field", "code", "message"]))
    }, ["code", "message", "timestamp", "fieldErrors"])}, ["error"]),
    "Health": obj({"status": text(enum=["UP", "DOWN"])}, ["status"]),
}


def envelope(data, code=200):
    return obj({"code": integer(enum=[code]), "message": text(), "data": data}, ["code", "message", "data"])


def page(item):
    return obj({"items": array(ref(item)), "page": integer(minimum=0), "size": integer(minimum=1, maximum=100),
                "totalElements": integer(minimum=0), "totalPages": integer(minimum=0)},
               ["items", "page", "size", "totalElements", "totalPages"])


for name in ["JobPostResponse", "JobSummary", "Skill", "SavedItem"]:
    schemas[name + "Page"] = page(name)


def param(name, schema, required=False, location="query", description=None):
    result = {"name": name, "in": location, "required": required, "schema": schema}
    if description:
        result["description"] = description
    return result


parameters = {
    "Id": param("id", uuid, True, "path"),
    "Page": param("page", integer(minimum=0, maximum=10000, default=0)),
    "Size": param("size", integer(minimum=1, maximum=100, default=20)),
    "Sort": param("sort", text(pattern="^(createdAt|publishedAt|salaryMin|salaryMax|deadline),(asc|desc)$", default="publishedAt,desc"),
                  description="Single sort field; jobPostId ASC is always appended to break ties. PostgreSQL default null ordering applies."),
    "Version": param("version", integer(minimum=0), True, description="Expected version from recruiter GET; repeated delete of an already deleted owned job returns 204."),
    "Status": param("status", text(enum=statuses), description="Effective status filter; deadline <= now is EXPIRED for ACTIVE/PAUSED rows."),
}
filter_fields = {
    "keyword": text(maxLength=200), "categoryId": integer(minimum=1), "location": text(maxLength=500),
    "provinceId": integer(minimum=1), "wardId": integer(minimum=1),
    "salaryMin": integer(minimum=0), "salaryMax": integer(minimum=0), "salaryCurrency": text(pattern="^[A-Z]{3}$"),
    "isSalaryNegotiable": scalar("boolean"), "experienceLevel": text(enum=experience),
    "jobType": text(enum=job_types), "workMode": text(enum=work_modes), "companyId": uuid,
}
for name, schema in filter_fields.items():
    parameters[name] = param(name, schema)
for name in ["provinceId", "wardId"]:
    parameters[name]["description"] = "Exact Job Service location ID; all provided IDs must match one address. Unknown or incompatible IDs return an empty page."


def p(name):
    return {"$ref": "#/components/parameters/" + name}


def body(name):
    return {"required": True, "content": {"application/json": {"schema": ref(name)}}}


responses = {}
for status, desc in {400: "Invalid body, query or reference; inspect fieldErrors when available", 401: "Missing, invalid or expired access token",
                     403: "Missing role or permission, or company not verified", 404: "Job or recruiter company not found; hidden and foreign-owned jobs also return 404",
                     409: "Stale version, invalid state transition or database conflict", 503: "Company Service unavailable or malformed response"}.items():
    responses[str(status)] = {"description": desc, "content": {"application/json": {"schema": ref("ErrorResponse")}}}


def operation(operation_id, summary_text, response_schema=None, status=200, authenticated=False, params=None, request=None, errors=(), description=""):
    success = {"description": "Success" if status != 204 else "No content"}
    if response_schema is not None:
        success["content"] = {"application/json": {"schema": envelope(response_schema, status)}}
    result = {"operationId": operation_id, "summary": summary_text, "security": [{"bearerAuth": []}] if authenticated else [],
              "responses": {str(status): success, **{str(code): {"$ref": "#/components/responses/" + str(code)} for code in errors}}}
    if description:
        result["description"] = description
    if params:
        result["parameters"] = params
    if request:
        result["requestBody"] = body(request)
    return result


filters = [p(name) for name in ["Page", "Size", "Sort", *filter_fields]]
auth_errors = (400, 401, 403, 404, 409, 503)
paths = {
    "/api/v1/recruiter/jobs": {
        "post": operation("createJobDraft", "Create a draft", ref("JobPostResponse"), 201, True, request="JobPostCreationRequest", errors=auth_errors,
                          description="Requires RECRUITER and job_post:create or job_post:*. Resolves company through Company Service using the caller token. Draft does not require VERIFIED. No payment or quota check."),
        "get": operation("listRecruiterJobs", "List jobs owned by the recruiter's company", ref("JobPostResponsePage"), authenticated=True,
                         params=[*filters, p("Status")], errors=(400, 401, 403, 404, 503),
                         description="Requires RECRUITER and job_post:read or job_post:*. Deleted jobs are excluded. companyId can narrow the result but never changes ownership."),
    },
    "/api/v1/recruiter/jobs/{id}": {
        "get": operation("getRecruiterJob", "Read an owned job", ref("JobPostResponse"), authenticated=True, params=[p("Id")], errors=(400, 401, 403, 404, 503)),
        "put": operation("replaceRecruiterJob", "Replace content and skill selection", ref("JobPostResponse"), authenticated=True, params=[p("Id")], request="JobPostUpdateRequest", errors=auth_errors,
                         description="Requires RECRUITER and job_post:update or job_post:*. DRAFT/ACTIVE/PAUSED only. ACTIVE updates also require current verified company and full publish validation. Content is replaced except omitted/null structured locations are preserved; client cannot set status or audit fields."),
        "delete": operation("deleteRecruiterJob", "Soft delete an owned job", status=204, authenticated=True, params=[p("Id"), p("Version")], errors=auth_errors,
                            description="Requires RECRUITER and job_post:delete or job_post:*. Immediately hidden from all read APIs. Repeat delete of an owned deleted row is 204; never-owned or missing ID is 404."),
    },
    "/api/v1/jobs": {"get": operation("searchJobs", "Search visible active jobs", ref("JobSummaryPage"), params=filters, errors=(400, 401), description=(
        "Only ACTIVE, future deadline, not deleted, and last known company eligibility is true. Company verification has no time limit; name or tax-code changes require verification again. Background synchronization preserves the last known state during Company outages. No REST call or write occurs in GET. "
        "Keyword matches literal case-insensitive substring of title or description; location is literal substring. Location ID filters match the same address without duplicate jobs. Legacy jobs need mapped IDs to match these filters. Numeric salary filters use inclusive range overlap, "
        "require salaryCurrency and exclude negotiable jobs. No currency conversion. Pagination uses zero-based offset and stable ID tie-breaker; concurrent mutations may shift pages."))},
    "/api/v1/jobs/{id}": {"get": operation("getPublicJob", "Read a visible job", ref("PublicJobDetail"), params=[p("Id")], errors=(400, 401, 404), description="Same visibility predicate as search and saved jobs. Hidden jobs return 404. GET never increases counters.")},
    "/api/v1/saved-jobs": {
        "get": operation("listSavedJobs", "List the candidate's currently visible saved jobs", ref("SavedItemPage"), authenticated=True, params=[p("Page"), p("Size")], errors=(400, 401, 403),
                         description="CANDIDATE role required. Sort savedAt DESC, saved row ID ASC. Hidden rows remain stored and reappear if a paused job becomes visible again."),
        "post": operation("saveJob", "Save a visible job idempotently", ref("SavedResult"), authenticated=True, request="SavedJobRequest", errors=(400, 401, 403, 404),
                          description="CANDIDATE role required. User ID comes only from JWT. INSERT ON CONFLICT ensures concurrent duplicates still return 200 with one row."),
        "delete": operation("unsaveJob", "Remove a saved job idempotently", status=204, authenticated=True,
                            params=[param("jobPostId", uuid, True)], errors=(400, 401, 403), description="CANDIDATE role required. Repeated removal returns 204 even if the job is hidden or missing."),
    },
    "/api/v1/job-categories": {"get": operation("listJobCategories", "List categories ordered by name and ID", array(ref("Category")), errors=(401,))},
    "/api/v1/skills": {"get": operation("listSkills", "Search and page skills ordered by name and ID", ref("SkillPage"),
                                        params=[param("q", text(maxLength=100, default="")), p("Page"), p("Size")], errors=(400, 401))},
}
paths["/api/v1/recruiter/jobs"]["post"]["responses"]["201"]["headers"] = {
    "Location": {"description": "Recruiter detail URI of the created draft", "schema": text()}}
for command, transition in {"publish": "DRAFT to ACTIVE", "pause": "ACTIVE to PAUSED", "resume": "PAUSED to ACTIVE", "close": "ACTIVE or PAUSED to CLOSED"}.items():
    paths["/api/v1/recruiter/jobs/{id}/" + command] = {"post": operation(
        command + "Job", transition, ref("JobPostResponse"), authenticated=True, params=[p("Id")], request="JobCommandRequest", errors=auth_errors,
        description=("Requires RECRUITER and job_post:update or job_post:*. Expected version required. CLOSED and EXPIRED are terminal. "
                     "Publish/resume require VERIFIED company and nonblank title, description, requirements, category, location, experienceLevel, jobType, "
                     "workMode, positive headCount, future deadline, and a complete salary range unless negotiable. Skills and benefits may be empty. "
                     "First publishedAt is retained on resume. No payment or quota checks."))}
for endpoint in ["health", "ready"]:
    paths["/" + endpoint] = {"get": {
        "operationId": endpoint, "summary": "Process liveness" if endpoint == "health" else "Database readiness", "security": [],
        "description": "Liveness has no dependency check. Readiness checks SELECT 1 only; Company outages do not make the whole service unready.",
        "responses": {"200": {"description": "UP", "content": {"application/json": {"schema": ref("Health")}}}},
    }}
    if endpoint == "ready":
        paths["/ready"]["get"]["responses"]["503"] = {"description": "Database unavailable", "content": {"application/json": {"schema": ref("Health")}}}

paths["/api/v1/job-locations"] = {"get": operation("listJobLocations", "List provinces/cities or direct children of parentId",
    array(ref("AdministrativeLocation")), params=[param("parentId", integer(minimum=1))], errors=(400, 401),
    description=("Local snapshot; no runtime external API calls. Without parentId returns root provinces/cities. "
                 "With parentId returns direct children; unknown parentId returns 400. IDs differ from Company Service locationId. "
                 "The catalog has two levels: province/city to ward/commune. Wards belong directly to provinces."))}

schemas["JobCategoryUpsertRequest"] = obj({
    "categoryName": text(minLength=1, maxLength=100, description="Trimmed; unique ignoring case."),
    "description": text(nullable=True, maxLength=1000),
    "industryId": integer(nullable=True, minimum=1, description="Optional company Industry ID; null/omitted removes the parent on PUT."),
    "isActive": scalar("boolean", nullable=True, default=True),
}, ["categoryName"])
schemas["AdminJobCategory"] = obj({
    "categoryId": integer(minimum=1), "categoryName": text(), "description": text(nullable=True),
    "industryId": integer(nullable=True, minimum=1), "industryName": text(nullable=True), "isActive": scalar("boolean"),
}, ["categoryId", "categoryName", "isActive"])
schemas["AdminJobCategoryPage"] = page("AdminJobCategory")
schemas["ErrorResponse"]["properties"]["error"]["properties"]["code"]["enum"].extend([
    "CATEGORY_NOT_FOUND", "CATEGORY_ALREADY_EXISTS", "CATEGORY_IN_USE", "INDUSTRY_NOT_FOUND"])
category_id = param("id", integer(minimum=1), True, "path")
paths["/api/v1/admin/job-categories"] = {
    "get": operation("listAdminJobCategories", "Search job positions including disabled positions", ref("AdminJobCategoryPage"),
        authenticated=True, params=[param("q", text(maxLength=100, default="")), param("industryId", integer(minimum=1)),
        param("isActive", scalar("boolean")), p("Page"), p("Size")], errors=(400, 401, 403, 503), description="Requires ADMIN role."),
    "post": operation("createAdminJobCategory", "Create a job position with an optional company industry parent", ref("AdminJobCategory"),
        201, True, request="JobCategoryUpsertRequest", errors=(400, 401, 403, 409, 503), description="Requires ADMIN role."),
}
paths["/api/v1/admin/job-categories"]["post"]["responses"]["201"]["headers"] = {
    "Location": {"description": "Admin detail URI", "schema": text()}}
paths["/api/v1/admin/job-categories/{id}"] = {
    "get": operation("getAdminJobCategory", "Get a job position and its current industry name", ref("AdminJobCategory"),
        authenticated=True, params=[category_id], errors=(400, 401, 403, 404, 503), description="Requires ADMIN role."),
    "put": operation("updateAdminJobCategory", "Replace a job position; null industryId removes the parent", ref("AdminJobCategory"),
        authenticated=True, params=[category_id], request="JobCategoryUpsertRequest", errors=auth_errors, description="Requires ADMIN role."),
    "delete": operation("deleteAdminJobCategory", "Delete a position not referenced by any job", status=204,
        authenticated=True, params=[category_id], errors=(400, 401, 403, 404, 409), description="Requires ADMIN role."),
}
paths["/api/v1/job-categories"]["get"]["description"] = "Only positions enabled for selection, ordered by name and ID."

contract = {
    "openapi": "3.0.3",
    "info": {"title": "Job Posting REST API", "version": "0.3.0", "description": (
        "REST contract for recruiter CRUD, lifecycle, public search, saved jobs and catalogs. Payment/quota is deferred. "
        "Admin job categories support optional company industry parents and industry-deletion events. All time values are ISO-8601 UTC. "
        "An Authorization header, if supplied on public routes, must still contain a valid access token.")},
    "paths": paths,
    "components": {"securitySchemes": {"bearerAuth": {"type": "http", "scheme": "bearer", "bearerFormat": "JWT"}},
                   "schemas": schemas, "parameters": parameters, "responses": responses},
}


def validate_references(value):
    if isinstance(value, dict):
        if "$ref" in value:
            path = value["$ref"]
            assert path.startswith("#/"), path
            target = contract
            for segment in path[2:].split("/"):
                target = target[segment]
        for child in value.values():
            validate_references(child)
    elif isinstance(value, list):
        for child in value:
            validate_references(child)


def yaml_lines(value, depth=0):
    indent = " " * depth
    if isinstance(value, dict):
        for key, child in value.items():
            prefix = indent + json.dumps(str(key), ensure_ascii=False) + ":"
            if isinstance(child, (dict, list)) and child:
                yield prefix
                yield from yaml_lines(child, depth + 2)
            else:
                yield prefix + " " + json.dumps(child, ensure_ascii=False)
    elif isinstance(value, list):
        for child in value:
            if isinstance(child, (dict, list)) and child:
                yield indent + "-"
                yield from yaml_lines(child, depth + 2)
            else:
                yield indent + "- " + json.dumps(child, ensure_ascii=False)


if __name__ == "__main__":
    validate_references(contract)
    operations = [op["operationId"] for path in paths.values() for op in path.values()]
    assert len(operations) == len(set(operations)) == 24
    destination = ROOT / "openapi.yaml"
    destination.write_text("\n".join(yaml_lines(contract)) + "\n", encoding="utf-8")
    print(f"Generated {destination.name}: {len(operations)} operations; all local refs resolved")
