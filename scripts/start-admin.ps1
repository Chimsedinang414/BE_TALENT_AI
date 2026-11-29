param([switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $repoRoot
try {
    $adminEnv = Join-Path $repoRoot '.env.admin.local'
    if (-not (Test-Path -LiteralPath $adminEnv)) {
        $randomBytes = New-Object byte[] 24
        $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($randomBytes) } finally { $rng.Dispose() }
        $randomHex = [BitConverter]::ToString($randomBytes).Replace('-', '').ToLowerInvariant()
        $email = 'admin.local.' + $randomHex.Substring(0, 12) + '@talentai.test'
        $password = 'DevA1!' + [Convert]::ToBase64String($randomBytes)
        $contents = "# Local development credentials. Never commit or share this file.`nADMIN_DEV_EMAIL=$email`nADMIN_DEV_PASSWORD=$password`n"
        [System.IO.File]::WriteAllText($adminEnv, $contents, [System.Text.UTF8Encoding]::new($false))
        Write-Output 'Generated separate development-admin credentials in .env.admin.local (ignored by Git).'
    }
    docker compose -f docker-compose.admin.yml config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Admin configuration is invalid. Check the missing variables listed above.' }
    # Limit build parallelism for Docker Desktop with 4 GB RAM.
    $oldParallelLimit = $env:COMPOSE_PARALLEL_LIMIT
    $env:COMPOSE_PARALLEL_LIMIT = '1'
    try {
        if (-not $SkipBuild) {
            foreach ($service in @('auth-service', 'api-gateway', 'company-service', 'job-posting-service', 'payment-service')) {
                if ($service -ne 'api-gateway') {
                    Write-Output "Packaging $service with local Maven/JDK 21..."
                    mvn -f "services/$service/pom.xml" '-Dmaven.test.skip=true' package -q
                    if ($LASTEXITCODE -ne 0) { throw "Maven package failed: $service" }
                }
                docker compose --progress plain -f docker-compose.admin.yml build $service
                if ($LASTEXITCODE -ne 0) { throw "Build failed: $service" }
                # Make login available before the remaining business services finish building.
                if ($service -eq 'api-gateway') {
                    docker compose --progress plain -f docker-compose.admin.yml up -d --no-build --quiet-pull auth-service api-gateway
                    if ($LASTEXITCODE -ne 0) { throw 'Auth or gateway failed to start.' }
                }
            }
        }
        docker compose --progress plain -f docker-compose.admin.yml up -d --no-build --quiet-pull --wait --wait-timeout 180
        if ($LASTEXITCODE -ne 0) { throw 'Admin services did not start. Inspect docker compose -f docker-compose.admin.yml logs --tail 80' }
    } finally { $env:COMPOSE_PARALLEL_LIMIT = $oldParallelLimit }
    docker compose -f docker-compose.admin.yml ps
} finally { Pop-Location }
