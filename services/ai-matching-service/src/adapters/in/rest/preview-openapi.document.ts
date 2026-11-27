const uuid = { type: "string", format: "uuid" };

const previewResult = {
    type: "object",
    required: ["matchId", "cvId", "resumeVersionId", "jobId", "jobVersion", "status"],
    properties: {
        matchId: uuid,
        cvId: uuid,
        resumeVersionId: uuid,
        jobId: uuid,
        jobVersion: { type: "integer", minimum: 0 },
        status: { type: "string", enum: ["SCORED", "FAILED"] },
        score: { type: "number", minimum: 0, maximum: 100 },
        semantic_score: { type: "number", minimum: 0, maximum: 100 },
        skill_score: { type: "number", minimum: 0, maximum: 100 },
        matched_skills: { type: "array", items: { type: "string" } },
        missing_skills: { type: "array", items: { type: "string" } },
        explanation: { type: "string" },
        field_scores: {
            type: "object",
            additionalProperties: { $ref: "#/components/schemas/FieldScore" },
        },
        errorCode: { type: "string", example: "AI_UNAVAILABLE" },
    },
};

const resultResponse = {
    description: "Stored preview result. FAILED has errorCode and no score.",
    content: {
        "application/json": {
            schema: { $ref: "#/components/schemas/PreviewResult" },
            examples: {
                scored: {
                    summary: "Scored preview",
                    value: {
                        matchId: "123e4567-e89b-42d3-a456-426614174000",
                        cvId: "123e4567-e89b-42d3-a456-426614174001",
                        resumeVersionId: "123e4567-e89b-42d3-a456-426614174011",
                        jobId: "123e4567-e89b-42d3-a456-426614174002",
                        jobVersion: 3,
                        status: "SCORED",
                        score: 75,
                        semantic_score: 70,
                        skill_score: 80,
                        matched_skills: ["TypeScript"],
                        missing_skills: ["React"],
                        explanation: "CV đáp ứng phần lớn yêu cầu.",
                        field_scores: {},
                    },
                },
                failed: {
                    summary: "AI did not return a result",
                    value: {
                        matchId: "123e4567-e89b-42d3-a456-426614174000",
                        cvId: "123e4567-e89b-42d3-a456-426614174001",
                        resumeVersionId: "123e4567-e89b-42d3-a456-426614174011",
                        jobId: "123e4567-e89b-42d3-a456-426614174002",
                        jobVersion: 3,
                        status: "FAILED",
                        errorCode: "AI_UNAVAILABLE",
                    },
                },
            },
        },
    },
};

export const previewOpenApiDocument = {
    openapi: "3.0.3",
    info: {
        title: "AI Matching Service — Candidate Preview",
        version: "1.0.0",
        description: "Ứng viên chọn CV và job để nhận điểm phù hợp. CV được lấy từ Profile Service; JD hiện tại được lấy từ Job Posting Service.",
    },
    servers: [{ url: "/", description: "Current origin" }],
    tags: [
        { name: "Candidate previews", description: "Chấm điểm độ phù hợp CV – JD cho ứng viên" },
        { name: "Health", description: "Kiểm tra tình trạng hoạt động của AI Matching Service" },
    ],
    components: {
        securitySchemes: {
            bearerAuth: { type: "http", scheme: "bearer", bearerFormat: "JWT" },
        },
        schemas: {
            PreviewRequest: {
                type: "object",
                required: ["cvId", "jobId"],
                properties: { cvId: uuid, jobId: uuid },
                example: {
                    cvId: "123e4567-e89b-42d3-a456-426614174001",
                    jobId: "123e4567-e89b-42d3-a456-426614174002",
                },
            },
            PreviewResult: previewResult,
            FieldScore: {
                type: "object",
                required: ["score", "status", "evidence", "requirement", "reason", "model"],
                properties: {
                    score: { type: "number", minimum: 0, maximum: 100 },
                    status: { type: "string" },
                    evidence: { type: "string" },
                    requirement: { type: "string" },
                    reason: { type: "string" },
                    model: { type: "string" },
                },
            },
        },
    },
    paths: {
        "/health": {
            get: {
                tags: ["Health"],
                summary: "Kiểm tra trạng thái hoạt động của service",
                operationId: "healthCheck",
                responses: {
                    "200": {
                        description: "Service đang hoạt động bình thường",
                        content: {
                            "application/json": {
                                schema: {
                                    type: "object",
                                    properties: { status: { type: "string", example: "ok" } },
                                },
                            },
                        },
                    },
                },
            },
        },
        "/api/v1/matching/previews": {
            post: {
                tags: ["Candidate previews"],
                summary: "Chấm độ phù hợp của CV với job hiện tại",
                description: "Chỉ ứng viên sở hữu CV được gọi. Cùng nội dung CV, version job và version model thì dùng lại kết quả đã lưu. Request chấm đồng bộ và có thể chờ AI tối đa 60 giây.",
                operationId: "createCandidatePreview",
                security: [{ bearerAuth: [] }],
                requestBody: {
                    required: true,
                    content: {
                        "application/json": {
                            schema: { $ref: "#/components/schemas/PreviewRequest" },
                        },
                    },
                },
                responses: {
                    "200": resultResponse,
                    "400": { description: "cvId hoặc jobId không hợp lệ" },
                    "401": { description: "Thiếu hoặc sai bearer token" },
                    "403": { description: "CV không thuộc ứng viên" },
                    "404": { description: "Job không tồn tại" },
                    "502": { description: "Profile Service hoặc Job Posting Service không khả dụng" },
                },
            },
        },
        "/api/v1/matching/previews/{matchId}": {
            get: {
                tags: ["Candidate previews"],
                summary: "Xem lại kết quả preview",
                operationId: "getCandidatePreview",
                security: [{ bearerAuth: [] }],
                parameters: [{ name: "matchId", in: "path", required: true, schema: uuid }],
                responses: {
                    "200": resultResponse,
                    "400": { description: "matchId không hợp lệ" },
                    "401": { description: "Thiếu hoặc sai bearer token" },
                    "403": { description: "CV không thuộc ứng viên" },
                    "404": { description: "Không tìm thấy preview" },
                },
            },
        },
    },
};
