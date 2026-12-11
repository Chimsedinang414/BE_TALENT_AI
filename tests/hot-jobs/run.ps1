param(
    [string]$MavenPath = '',
    [string]$JavaHome = '',
    [ValidateRange(1024,65535)][int]$Port = 25439,
    [ValidateSet('subscription-service','payment-service','job-posting-service')]
    [string[]]$Services = @('subscription-service','payment-service','job-posting-service')
)
$ErrorActionPreference = 'Stop'
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$containerName = 'talentai-hot-tests-' + [Guid]::NewGuid().ToString('N').Substring(0,10)
$containerId = $null
$testEnvironment = @{
    DB_URL = "jdbc:postgresql://localhost:$Port/jobs_qa?currentSchema=jobs"
    JOBS_DB_URL = "jdbc:postgresql://localhost:$Port/jobs_qa?currentSchema=jobs"
    DB_USERNAME = 'hot_test'; DB_PASSWORD = 'hot_test_local'
    JOBS_DB_USER = 'hot_test'; JOBS_DB_PASSWORD = 'hot_test_local'
    MIGRATION_DB_USERNAME = 'hot_test'; MIGRATION_DB_PASSWORD = 'hot_test_local'
    JWT_SECRET = 'hot-tests-local-secret-with-at-least-32-bytes'
}
$previousEnvironment = @{}
if ($JavaHome) { $testEnvironment['JAVA_HOME'] = $JavaHome }
foreach ($name in $testEnvironment.Keys) {
    $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name,'Process')
}
if (-not $MavenPath) {
    $mavenCommand = Get-Command mvn -ErrorAction SilentlyContinue
    $MavenPath = if ($mavenCommand) { $mavenCommand.Source } else { Join-Path $repoRoot 'services/job-posting-service/mvnw.cmd' }
}
$logs = Join-Path $repoRoot '.tmp/hot-jobs'
New-Item -ItemType Directory -Force -Path $logs | Out-Null
Push-Location $repoRoot
try {
    foreach ($name in $testEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name,$testEnvironment[$name],'Process')
    }
    $started = & docker run --rm -d --name $containerName -e POSTGRES_USER=hot_test -e POSTGRES_PASSWORD=hot_test_local -e POSTGRES_DB=jobs_qa -p "127.0.0.1:${Port}:5432" postgres:17-alpine
    if ($LASTEXITCODE -ne 0) { throw 'Could not start isolated PostgreSQL. Check Docker and the selected port.' }
    $containerId = ($started | Select-Object -Last 1).Trim()
    if ($containerId -notmatch '^[a-f0-9]{64}$') { throw 'Unexpected Docker container identifier' }
    $ready = $false
    for ($attempt=0; $attempt -lt 30; $attempt++) {
        & docker exec $containerId pg_isready -h 127.0.0.1 -U hot_test -d jobs_qa *> $null
        if ($LASTEXITCODE -eq 0) { $ready=$true; break }
        Start-Sleep -Milliseconds 500
    }
    if (-not $ready) { throw 'Temporary PostgreSQL did not become ready' }
    & docker exec $containerId psql -U hot_test -d jobs_qa -v ON_ERROR_STOP=1 -c 'CREATE SCHEMA jobs; CREATE SCHEMA subscription; CREATE SCHEMA payment; CREATE TABLE jobs.outbox(id BIGSERIAL PRIMARY KEY,aggregate_type VARCHAR(100) NOT NULL,aggregate_id VARCHAR(100) NOT NULL,event_type VARCHAR(100) NOT NULL,payload JSONB NOT NULL,created_at TIMESTAMPTZ NOT NULL DEFAULT now(),published_at TIMESTAMPTZ,retry_count INT NOT NULL DEFAULT 0);'
    if ($LASTEXITCODE -ne 0) { throw 'Could not create test infrastructure fixture' }
    foreach ($service in $Services) {
        $log = Join-Path $logs "$service.log"
        Write-Host "Testing $service against isolated PostgreSQL; log: $log"
        # Windows PowerShell can turn native stderr warnings into terminating errors.
        $ErrorActionPreference = 'Continue'
        & $MavenPath -q -f "services/$service/pom.xml" '-Dhot.tests.postgres=true' "-Dhot.tests.postgres.url=jdbc:postgresql://localhost:$Port/jobs_qa" '-Dspring.kafka.listener.auto-startup=false' '-Djobs.auth-events-consumer-enabled=false' '-Djobs.scheduling-enabled=false' '-Djobs.grpc.enabled=false' clean test *> $log
        $testExit = $LASTEXITCODE
        $ErrorActionPreference = 'Stop'
        if ($testExit -ne 0) {
            Get-Content -LiteralPath $log -Tail 30
            throw "$service tests failed; see $log"
        }
        Write-Host "$service passed"
    }
} finally {
    if ($containerId -and $containerId -match '^[a-f0-9]{64}$') {
        & docker stop $containerId | Out-Null
    }
    foreach ($name in $previousEnvironment.Keys) {
        [Environment]::SetEnvironmentVariable($name,$previousEnvironment[$name],'Process')
    }
    Pop-Location
}
