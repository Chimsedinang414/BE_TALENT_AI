<#
.SYNOPSIS
    Script điều phối thực thi Bộ Kiểm Thử Hiệu Năng k6 — Tải lên & Nộp đơn CV trên Windows.
.DESCRIPTION
    Thực thi 10 ca kiểm thử hiệu năng từ PERF-CV-001 đến PERF-CV-010 trỏ vào VPS hoặc localhost.
.PARAMETER Case
    Mã ca kiểm thử: "01" đến "10" hoặc "all" (mặc định: "all").
.PARAMETER BaseUrl
    Địa chỉ Base URL của Gateway (ví dụ: http://172.31.46.67:3000 hoặc http://localhost:3000).
.EXAMPLE
    .\run-cv-apply-suite.ps1 -Case 01 -BaseUrl http://172.31.46.67:3000
#>

param(
    [string]$Case = "all",
    [string]$BaseUrl = $env:BASE_URL,
    [string]$AuthEmail = $env:AUTH_EMAIL,
    [string]$AuthPassword = $env:AUTH_PASSWORD,
    [string]$RecruiterEmail = $env:RECRUITER_EMAIL,
    [string]$RecruiterPassword = $env:RECRUITER_PASSWORD,
    [string]$ExpectedRateLimitMax = $env:EXPECTED_RATE_LIMIT_MAX
)

$ErrorActionPreference = "Continue"

if (-not $BaseUrl) { $BaseUrl = "http://localhost:3000" }
if (-not $AuthEmail) { $AuthEmail = "perf_test@talentai.vn" }
if (-not $AuthPassword) { $AuthPassword = "PerfTest@2024!" }
if (-not $RecruiterEmail) { $RecruiterEmail = "recruiter_test@talentai.vn" }
if (-not $RecruiterPassword) { $RecruiterPassword = "RecruiterTest@2024!" }
if (-not $ExpectedRateLimitMax) { $ExpectedRateLimitMax = "100" }

$k6Dir = $PSScriptRoot
Set-Location $k6Dir

$reportsDir = Join-Path $k6Dir "reports"
if (-not (Test-Path $reportsDir)) {
    New-Item -ItemType Directory -Path $reportsDir | Out-Null
}

Write-Host "===================================================================" -ForegroundColor Cyan
Write-Host "   TalentAI — k6 Performance Test Runner: CV Upload & Apply Suite   " -ForegroundColor Cyan
Write-Host "===================================================================" -ForegroundColor Cyan
Write-Host "Target Server (BASE_URL) : $BaseUrl" -ForegroundColor Yellow
Write-Host "Candidate Test Email     : $AuthEmail" -ForegroundColor Yellow
Write-Host "Recruiter Test Email     : $RecruiterEmail" -ForegroundColor Yellow
Write-Host "Report Output Directory  : $reportsDir" -ForegroundColor Yellow
Write-Host ""

$scenarios = @{
    "01" = @{ Path = "scenarios/02-cv-apply/01-upload-smoke-1vu.js"; Name = "PERF-CV-001 (Smoke 1 VU — Upload & Apply Checksum)" }
    "02" = @{ Path = "scenarios/02-cv-apply/02-upload-baseline-5vu.js"; Name = "PERF-CV-002 (Baseline 5 VU — Sustained Load 5m)" }
    "03" = @{ Path = "scenarios/02-cv-apply/03-target-load-apply-20vu.js"; Name = "PERF-CV-003 (Target Load 20 VU — Sustained Apply 10m)" }
    "04" = @{ Path = "scenarios/02-cv-apply/04-cv-max-size.js"; Name = "PERF-CV-004 (Max Size CV — Near Limit 4.8MB 5 VU)" }
    "05" = @{ Path = "scenarios/02-cv-apply/05-mixed-cv-sizes.js"; Name = "PERF-CV-005 (Mixed CV Sizes & Types — 15 VU 10m)" }
    "06" = @{ Path = "scenarios/02-cv-apply/06-hr-cv-download-20vu.js"; Name = "PERF-CV-006 (HR CV Concurrent Download — 20 VU 5m)" }
    "07" = @{ Path = "scenarios/02-cv-apply/07-spike-apply-burst.js"; Name = "PERF-CV-007 (Spike Burst 50 VU — 15s Burst & Recovery)" }
    "08" = @{ Path = "scenarios/02-cv-apply/08-soak-apply-30m.js"; Name = "PERF-CV-008 (Soak Endurance Test — 10 VU 30m)" }
    "09" = @{ Path = "scenarios/02-cv-apply/09-deduplication-idempotency.js"; Name = "PERF-CV-009 (Deduplication / Idempotency — Double Submit 10 VU)" }
    "10" = @{ Path = "scenarios/02-cv-apply/10-mixed-upload-download.js"; Name = "PERF-CV-010 (Concurrent Bidirectional — Upload & Download 30 VU)" }
    "11" = @{ Path = "scenarios/02-cv-apply/11-gateway-rate-limit.js"; Name = "PERF-CV-011 (Gateway Rate Limit — isolated 429 behavior)" }
}

function Execute-Test([string]$key) {
    if (-not $scenarios.ContainsKey($key)) {
        Write-Host "[LỖI] Không tìm thấy kịch bản với mã: $key" -ForegroundColor Red
        return
    }

    $item = $scenarios[$key]
    $scriptPath = $item.Path
    $name = $item.Name
    $timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
    $reportFile = Join-Path $reportsDir "report-cv-$key-$timestamp.json"

    Write-Host "-------------------------------------------------------------------" -ForegroundColor Blue
    Write-Host "▶ ĐANG CHẠY: $name" -ForegroundColor Yellow
    Write-Host "  File kịch bản: $scriptPath" -ForegroundColor DarkGray
    Write-Host "-------------------------------------------------------------------" -ForegroundColor Blue

    k6 run `
        --env BASE_URL="$BaseUrl" `
        --env AUTH_EMAIL="$AuthEmail" `
        --env AUTH_PASSWORD="$AuthPassword" `
        --env RECRUITER_EMAIL="$RecruiterEmail" `
        --env RECRUITER_PASSWORD="$RecruiterPassword" `
        --env EXPECTED_RATE_LIMIT_MAX="$ExpectedRateLimitMax" `
        --summary-export="$reportFile" `
        $scriptPath

    if ($LASTEXITCODE -eq 0) {
        Write-Host "✔ [THÀNH CÔNG] $name đạt chuẩn SLA.`n" -ForegroundColor Green
    } else {
        Write-Host "✖ [CẢNH BÁO] $name vi phạm ngưỡng SLA (Exit code: $LASTEXITCODE).`n" -ForegroundColor Red
    }
}

if ($Case -eq "all") {
    $keys = "01", "02", "03", "04", "05", "06", "07", "08", "09", "10"
    foreach ($k in $keys) {
        Execute-Test $k
        Start-Sleep -Seconds 2
    }
    Write-Host "===================================================================" -ForegroundColor Green
    Write-Host "          ĐÃ HOÀN THÀNH TOÀN BỘ 10 CA KIỂM THỬ HIỆU NĂNG!          " -ForegroundColor Green
    Write-Host "===================================================================" -ForegroundColor Green
} else {
    $formattedKey = if ($Case.Length -eq 1) { "0$Case" } else { $Case }
    Execute-Test $formattedKey
}

