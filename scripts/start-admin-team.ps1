param([switch]$SkipBuild, [switch]$PrepareOnly)
$ErrorActionPreference = 'Stop'
$teamRoot = Split-Path -Parent $PSScriptRoot
$teamEnvFile = Join-Path $teamRoot '.env.admin-team.local'
Push-Location $teamRoot
try {
    docker info --format '{{.ServerVersion}}' | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Start Docker Desktop first.' }
    if (!(Test-Path -LiteralPath $teamEnvFile)) {
        function New-LocalSecret([int]$count=32) {
            $bytes=New-Object byte[] $count
            $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
            try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
            return [Convert]::ToBase64String($bytes)
        }
        $settings=@(
            '# Private local-only settings. Do not commit.'
            ('ADMIN_TEAM_DB_PASSWORD='+(New-LocalSecret))
            ('ADMIN_TEAM_REDIS_PASSWORD='+(New-LocalSecret))
            ('ADMIN_TEAM_JWT_SECRET='+(New-LocalSecret 48))
            ('ADMIN_TEAM_EMAIL=admin.local.'+[Guid]::NewGuid().ToString('N').Substring(0,12)+'@talentai.test')
            ('ADMIN_TEAM_PASSWORD=LocalA1!'+(New-LocalSecret 18))
            'ADMIN_TEAM_GATEWAY_PORT=8000'
        )
        [IO.File]::WriteAllText($teamEnvFile,($settings -join "`n")+"`n",[Text.UTF8Encoding]::new($false))
        Write-Output 'Generated .env.admin-team.local. Open it locally for your Admin credentials.'
    }
    $composeArgs=@('compose','-p','talentai-admin-team','--env-file',$teamEnvFile,'-f','docker-compose.admin-team.yml')
    & docker @composeArgs config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Invalid team stack configuration.' }
    if ($PrepareOnly) { Write-Output 'Configuration prepared; no containers started.'; return }
    if (!(Test-Path -LiteralPath 'services/company-service/src/main/java/com/searchjob/company/adapter/in/web/AdminLocationController.java')) {
        throw 'This checkout lacks upstream Admin location API (0aae146). Integrate that source before starting the full Admin handoff. No containers started.'
    }
    $portLine=Get-Content -LiteralPath $teamEnvFile | Where-Object { $_ -match '^ADMIN_TEAM_GATEWAY_PORT=' }
    if (@($portLine).Count -ne 1) { throw 'Expected one ADMIN_TEAM_GATEWAY_PORT in the private team env.' }
    $teamPort=[int](($portLine -split '=',2)[1])
    if ($teamPort -lt 1 -or $teamPort -gt 65535) { throw 'Invalid local Gateway port.' }
    $listener=Get-NetTCPConnection -LocalPort $teamPort -State Listen -ErrorAction SilentlyContinue
    $publishedContainers=& docker ps --filter "publish=$teamPort" --format '{{.Names}}'
    if (@($publishedContainers | Where-Object { $_ -notlike 'talentai-admin-team-*' }).Count) { throw "Port $teamPort is published by another Docker project. Stop that project first." }
    $existingProjectPorts=& docker ps --filter 'label=com.docker.compose.project=talentai-admin-team' --format '{{.Ports}}'
    if ($listener -and !($existingProjectPorts -match ":${teamPort}->")) { throw "Port $teamPort is occupied by another process/stack. Stop it before starting this stack." }
    if (!$SkipBuild) {
        foreach ($name in @('auth-service','company-service','job-posting-service','payment-service','notification-service','api-gateway')) {
            & docker @composeArgs build $name
            if ($LASTEXITCODE -ne 0) { throw "Build failed: $name. No database reset was performed." }
        }
    }
    & docker @composeArgs up -d --no-build --wait --wait-timeout 360
    if ($LASTEXITCODE -ne 0) { throw 'Startup incomplete. Inspect docker compose logs for this project; do not delete volumes.' }
    & docker @composeArgs ps
    Write-Output "Gateway: http://localhost:$teamPort. Use credentials from .env.admin-team.local; existing accounts are never reset by this script."
} finally { Pop-Location }
