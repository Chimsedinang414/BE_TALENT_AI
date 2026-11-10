#!/bin/bash
# =============================================================================
# Script điều phối thực thi Bộ Kiểm Thử Hiệu Năng k6 — Tải lên & Nộp đơn CV
# (Hạng mục 2: PERF-CV-001 -> PERF-CV-010)
# Môi trường hỗ trợ: Linux VPS, AWS EC2, macOS, Git Bash / WSL
# =============================================================================

set -e

# Màu sắc console
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

# Thư mục gốc k6
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

# Cấu hình biến môi trường mặc định (có thể ghi đè qua env hoặc cờ)
export BASE_URL="${BASE_URL:-http://localhost:3000}"
export AUTH_EMAIL="${AUTH_EMAIL:-perf_test@talentai.vn}"
export AUTH_PASSWORD="${AUTH_PASSWORD:-PerfTest@2024!}"
export RECRUITER_EMAIL="${RECRUITER_EMAIL:-recruiter_test@talentai.vn}"
export RECRUITER_PASSWORD="${RECRUITER_PASSWORD:-RecruiterTest@2024!}"
export EXPECTED_RATE_LIMIT_MAX="${EXPECTED_RATE_LIMIT_MAX:-100}"
export REPORTS_DIR="$SCRIPT_DIR/reports"

mkdir -p "$REPORTS_DIR"

echo -e "${CYAN}===================================================================${NC}"
echo -e "${CYAN}   TalentAI — k6 Performance Test Runner: CV Upload & Apply Suite   ${NC}"
echo -e "${CYAN}===================================================================${NC}"
echo -e "Target Server (BASE_URL) : ${YELLOW}$BASE_URL${NC}"
echo -e "Candidate Test Email     : ${YELLOW}$AUTH_EMAIL${NC}"
echo -e "Recruiter Test Email     : ${YELLOW}$RECRUITER_EMAIL${NC}"
echo -e "Report Output Directory  : ${YELLOW}$REPORTS_DIR${NC}"
echo ""

# Kiểm tra cài đặt k6
if ! command -v k6 &> /dev/null; then
    echo -e "${RED}[LỖI] Chưa tìm thấy k6 trên hệ thống VPS!${NC}"
    echo -e "${YELLOW}Vui lòng cài đặt k6 bằng lệnh sau trên Ubuntu/Debian:${NC}"
    echo "  sudo gpg -k"
    echo "  sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69"
    echo "  echo \"deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main\" | sudo tee /etc/apt/sources.list.d/k6.list"
    echo "  sudo apt-get update && sudo apt-get install -y k6"
    exit 1
fi

K6_VERSION=$(k6 version)
echo -e "${GREEN}[OK] Phát hiện k6:${NC} $K6_VERSION"
echo ""

# Bảng kịch bản 10 ca kiểm thử CV Apply
declare -A SCENARIOS=(
    ["01"]="scenarios/02-cv-apply/01-upload-smoke-1vu.js"
    ["02"]="scenarios/02-cv-apply/02-upload-baseline-5vu.js"
    ["03"]="scenarios/02-cv-apply/03-target-load-apply-20vu.js"
    ["04"]="scenarios/02-cv-apply/04-cv-max-size.js"
    ["05"]="scenarios/02-cv-apply/05-mixed-cv-sizes.js"
    ["06"]="scenarios/02-cv-apply/06-hr-cv-download-20vu.js"
    ["07"]="scenarios/02-cv-apply/07-spike-apply-burst.js"
    ["08"]="scenarios/02-cv-apply/08-soak-apply-30m.js"
    ["09"]="scenarios/02-cv-apply/09-deduplication-idempotency.js"
    ["10"]="scenarios/02-cv-apply/10-mixed-upload-download.js"
    ["11"]="scenarios/02-cv-apply/11-gateway-rate-limit.js"
)

declare -A SCENARIO_NAMES=(
    ["01"]="PERF-CV-001 (Smoke 1 VU — Upload & Apply Checksum)"
    ["02"]="PERF-CV-002 (Baseline 5 VU — Sustained Load 5m)"
    ["03"]="PERF-CV-003 (Target Load 20 VU — Sustained Apply 10m)"
    ["04"]="PERF-CV-004 (Max Size CV — Near Limit 4.8MB 5 VU)"
    ["05"]="PERF-CV-005 (Mixed CV Sizes & Types — 15 VU 10m)"
    ["06"]="PERF-CV-006 (HR CV Concurrent Download — 20 VU 5m)"
    ["07"]="PERF-CV-007 (Spike Burst 50 VU — 15s Burst & Recovery)"
    ["08"]="PERF-CV-008 (Soak Endurance Test — 10 VU 30m)"
    ["09"]="PERF-CV-009 (Deduplication / Idempotency — Double Submit 10 VU)"
    ["10"]="PERF-CV-010 (Concurrent Bidirectional — Upload & Download 30 VU)"
    ["11"]="PERF-CV-011 (Gateway Rate Limit — isolated 429 behavior)"
)

run_test() {
    local key="$1"
    local script_file="${SCENARIOS[$key]}"
    local name="${SCENARIO_NAMES[$key]}"
    local report_file="$REPORTS_DIR/report-cv-${key}-$(date +%Y%m%d_%H%M%S).json"

    if [ -z "$script_file" ]; then
        echo -e "${RED}[LỖI] Không tìm thấy mã kịch bản: $key${NC}"
        return 1
    fi

    echo -e "${BLUE}-------------------------------------------------------------------${NC}"
    echo -e "${BLUE}▶ ĐANG CHẠY: ${YELLOW}$name${NC}"
    echo -e "${BLUE}  Kịch bản: $script_file${NC}"
    echo -e "${BLUE}-------------------------------------------------------------------${NC}"

    k6 run \
        --env BASE_URL="$BASE_URL" \
        --env AUTH_EMAIL="$AUTH_EMAIL" \
        --env AUTH_PASSWORD="$AUTH_PASSWORD" \
        --env RECRUITER_EMAIL="$RECRUITER_EMAIL" \
        --env RECRUITER_PASSWORD="$RECRUITER_PASSWORD" \
        --env EXPECTED_RATE_LIMIT_MAX="$EXPECTED_RATE_LIMIT_MAX" \
        --summary-export="$report_file" \
        "$script_file"

    local exit_code=$?
    if [ $exit_code -eq 0 ]; then
        echo -e "${GREEN}✔ [THÀNH CÔNG] $name đạt chuẩn SLA.${NC}"
    else
        echo -e "${RED}✖ [CẢNH BÁO / THẤT BẠI] $name không đạt ngưỡng SLA (Exit code: $exit_code).${NC}"
    fi
    echo ""
}

# Lựa chọn tham số truyền vào
TARGET_CASE="${1:-all}"

if [ "$TARGET_CASE" == "all" ]; then
    echo -e "${CYAN}Chế độ: Chạy toàn bộ 10 ca kiểm thử tuần tự${NC}"
    for k in "01" "02" "03" "04" "05" "06" "07" "08" "09" "10"; do
        run_test "$k"
        sleep 3
    done
    echo -e "${GREEN}===================================================================${NC}"
    echo -e "${GREEN}       ĐÃ HOÀN THÀNH TOÀN BỘ BỘ TEST HIỆU NĂNG CV TRÊN VPS!        ${NC}"
    echo -e "${GREEN}===================================================================${NC}"
else
    # Chuẩn hóa nếu user truyền số đơn '1' -> '01'
    if [ ${#TARGET_CASE} -eq 1 ]; then
        TARGET_CASE="0$TARGET_CASE"
    fi
    run_test "$TARGET_CASE"
fi

