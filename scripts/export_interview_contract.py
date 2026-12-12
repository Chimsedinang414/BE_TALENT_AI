"""Export the interview group from /v3/api-docs captured by InterviewApiIntegrationTests."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / "services/application-service/target/interviews.openapi.json"
target = ROOT / "shared/contracts/interviews.openapi.json"
api = json.loads(source.read_text(encoding="utf-8"))
paths = {path: operations for path, operations in api["paths"].items() if "/interviews" in path}
schemas = api["components"]["schemas"]
selected = {}


def visit(value):
    if isinstance(value, dict):
        ref = value.get("$ref", "")
        prefix = "#/components/schemas/"
        if ref.startswith(prefix):
            name = ref[len(prefix):]
            if name not in selected:
                selected[name] = schemas[name]
                visit(schemas[name])
        for child in value.values():
            visit(child)
    elif isinstance(value, list):
        for child in value:
            visit(child)


visit(paths)
contract = {
    "openapi": api["openapi"],
    "info": {"title": "TalentAI - API phỏng vấn", "version": "1.0.0", "description": "Xuất từ Swagger của application-service. Xem services/application-service/INTERVIEWS.md để biết luồng nghiệp vụ, xử lý đồng thời và tích hợp giao diện."},
    "servers": [{"url": "http://localhost:3005", "description": "Dịch vụ hồ sơ ứng tuyển; gateway sử dụng cùng các đường dẫn /api/v1"}],
    "security": api.get("security", []),
    "tags": [tag for tag in api.get("tags", []) if tag["name"] in ("Phỏng vấn - Nhà tuyển dụng", "Phỏng vấn - Ứng viên")],
    "paths": paths,
    "components": {"schemas": dict(sorted(selected.items())), "securitySchemes": api["components"].get("securitySchemes", {})},
}
target.parent.mkdir(parents=True, exist_ok=True)
target.write_text(json.dumps(contract, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(f"Exported {len(paths)} paths and {len(selected)} schemas to {target.relative_to(ROOT)}")
