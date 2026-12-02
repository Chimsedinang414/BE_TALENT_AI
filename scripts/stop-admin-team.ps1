$ErrorActionPreference='Stop'
$teamRoot=Split-Path -Parent $PSScriptRoot
Push-Location $teamRoot
try {
    if (!(Test-Path -LiteralPath '.env.admin-team.local')) { throw 'Missing team env file; no project changed.' }
    docker compose -p talentai-admin-team --env-file .env.admin-team.local -f docker-compose.admin-team.yml stop --timeout 30
    if ($LASTEXITCODE -ne 0) { throw 'Stop failed; inspect project status.' }
    Write-Output 'Stopped team stack. Containers, database and volumes retained.'
} finally { Pop-Location }
