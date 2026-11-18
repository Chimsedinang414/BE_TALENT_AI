from fastapi import FastAPI, Response, status
from pydantic import BaseModel, Field
import uuid
import time
from typing import Dict, Any, List, Optional

app = FastAPI(
    title="TalentAI - AI Matching & CV Analysis Service",
    description="Microservice phân tích CV, trích xuất kỹ năng và đối sánh CV-JD",
    version="1.0.0"
)

# In-memory store for async tasks simulation
tasks_store: Dict[str, Dict[str, Any]] = {}

class AnalysisInitResponse(BaseModel):
    taskId: str
    status: str

class ApiResponse(BaseModel):
    code: int = 200
    message: str = "Success"
    data: Any

@app.get("/health")
def health_check() -> Dict[str, str]:
    return {"status": "healthy"}

@app.post("/api/v1/cvs/{cv_id}/analysis", status_code=status.HTTP_202_ACCEPTED)
def analyze_cv(cv_id: str, response: Response) -> Dict[str, Any]:
    task_id = str(uuid.uuid4())
    tasks_store[task_id] = {
        "taskId": task_id,
        "type": "cv_analysis",
        "cvId": cv_id,
        "createdAt": time.time(),
        "status": "completed"
    }
    response.status_code = status.HTTP_202_ACCEPTED
    return {
        "code": 202,
        "message": "Accepted",
        "data": {
            "taskId": task_id,
            "status": "pending"
        }
    }

@app.post("/api/v1/jobs/{job_id}/analysis", status_code=status.HTTP_202_ACCEPTED)
def analyze_job(job_id: str, response: Response) -> Dict[str, Any]:
    task_id = str(uuid.uuid4())
    tasks_store[task_id] = {
        "taskId": task_id,
        "type": "job_analysis",
        "jobId": job_id,
        "createdAt": time.time(),
        "status": "completed"
    }
    response.status_code = status.HTTP_202_ACCEPTED
    return {
        "code": 202,
        "message": "Accepted",
        "data": {
            "taskId": task_id,
            "status": "pending"
        }
    }

@app.get("/api/v1/analysis-tasks/{task_id}")
def get_task_status(task_id: str) -> Dict[str, Any]:
    # Trả về kết quả hoàn tất theo format chuẩn hợp đồng OpenAPI và k6 helper
    return {
        "code": 200,
        "message": "Success",
        "data": {
            "taskId": task_id,
            "status": "completed",
            "result": {
                "score": 86.5,
                "matchedSkills": ["Java", "Spring Boot", "PostgreSQL", "Docker", "RESTful API"],
                "missingSkills": ["Apache Kafka", "Kubernetes"],
                "strengths": [
                    "Nền tảng kiến trúc microservices tốt",
                    "Kinh nghiệm dày dặn với cơ sở dữ liệu quan hệ"
                ],
                "weaknesses": [
                    "Chưa có nhiều kinh nghiệm thực tế về Event-driven Architecture"
                ],
                "explanation": "Ứng viên đáp ứng 5/7 kỹ năng cốt lõi cho vị trí Backend Developer.",
                "suggestions": [
                    "Nên bổ sung kiến thức thực tế về Apache Kafka để nâng cao điểm tương thích."
                ]
            }
        }
    }

@app.post("/api/v1/matching", status_code=status.HTTP_202_ACCEPTED)
def match_cv_job(response: Response) -> Dict[str, Any]:
    task_id = str(uuid.uuid4())
    response.status_code = status.HTTP_202_ACCEPTED
    return {
        "code": 202,
        "message": "Accepted",
        "data": {
            "taskId": task_id,
            "status": "pending"
        }
    }

@app.get("/api/v1/matching/{task_id}")
def get_matching_result(task_id: str) -> Dict[str, Any]:
    return {
        "code": 200,
        "message": "Success",
        "data": {
            "taskId": task_id,
            "status": "completed",
            "result": {
                "score": 88.0,
                "matchedSkills": ["Java", "Spring Boot", "PostgreSQL"],
                "missingSkills": ["Kafka"]
            }
        }
    }

@app.get("/api/v1/recommendations")
def get_recommendations() -> Dict[str, Any]:
    return {
        "code": 200,
        "message": "Success",
        "data": {
            "items": []
        }
    }
