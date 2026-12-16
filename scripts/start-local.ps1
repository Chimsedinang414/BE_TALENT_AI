[CmdletBinding()]
param(
    [string]$EnvFile = '.env',
    [string]$ProjectName,
    [switch]$SkipBuild,
    [switch]$CheckOnly,
    [ValidateRange(60, 3600)]
    [int]$StartupTimeoutSeconds = 900
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path $PSScriptRoot -Parent
if (-not [System.IO.Path]::IsPathRooted($EnvFile)) {
    $EnvFile = Join-Path $repoRoot $EnvFile
}
if (-not (Test-Path -LiteralPath $EnvFile -PathType Leaf)) {
    throw 'Create .env first: Copy-Item .env.example .env, then fill the credentials. See LOCAL_RUN.md.'
}

# Validate names/values without printing credentials or importing them into the host environment.
$settings = @{}
foreach ($line in Get-Content -LiteralPath $EnvFile) {
    if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
        $name = $Matches[1]
        $value = $Matches[2].Trim()
        if ($value.Length -ge 2 -and (
            ($value.StartsWith('"') -and $value.EndsWith('"')) -or
            ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $settings[$name] = $value
    }
}
function Get-Setting([string]$Name) {
    $override = [Environment]::GetEnvironmentVariable($Name)
    if ($null -ne $override) { return $override }
    return $settings[$Name]
}

$required = @(
    'POSTGRES_ADMIN_PASSWORD', 'MONGO_ADMIN_PASSWORD', 'REDIS_PASSWORD',
    'AUTH_DB_PASSWORD', 'COMPANY_DB_PASSWORD', 'JOBS_DB_PASSWORD', 'APP_DB_PASSWORD',
    'MATCHING_DB_PASSWORD', 'PAY_DB_PASSWORD', 'SUB_DB_PASSWORD',
    'PROFILE_DB_PASSWORD', 'NTF_DB_PASSWORD', 'BLOG_DB_PASSWORD', 'JWT_SECRET',
    'JOBS_GRPC_SERVICE_TOKEN', 'MATCHING_SERVICE_TOKEN',
    'APP_CDC_DB_PASSWORD', 'COMPANY_CDC_DB_PASSWORD', 'JOBS_CDC_DB_PASSWORD',
    'AI_SERVER_URL', 'AI_SERVER_TOKEN',
    'CLOUDINARY_CLOUD_NAME', 'CLOUDINARY_API_KEY', 'CLOUDINARY_API_SECRET',
    'MAIL_HOST', 'MAIL_USERNAME', 'MAIL_PASSWORD', 'SMTP_HOST', 'SMTP_USER', 'SMTP_PASSWORD'
)
$missing = @($required | Where-Object {
    $value = Get-Setting $_
    [string]::IsNullOrWhiteSpace($value) -or $value -match '<[^>]+>|^(CHANGE_ME|changeme)$'
})
if ($missing.Count -gt 0) {
    throw ('Fill these .env values before starting: ' + ($missing -join ', '))
}
foreach ($name in @('JOBS_GRPC_SERVICE_TOKEN', 'MATCHING_SERVICE_TOKEN')) {
    if ((Get-Setting $name).Length -lt 32) { throw "$name must contain at least 32 characters." }
}
$jwtSecret = Get-Setting 'JWT_SECRET'
try { $jwtKey = [Convert]::FromBase64String($jwtSecret) }
catch { $jwtKey = [System.Text.Encoding]::UTF8.GetBytes($jwtSecret) }
if ($jwtKey.Length -lt 32) {
    throw 'JWT_SECRET must provide at least 32 key bytes. See the Base64 key generator in LOCAL_RUN.md.'
}

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw 'Install/start Docker Desktop with Linux containers.' }
if (-not (Get-Command python -ErrorAction SilentlyContinue)) { throw 'Python 3.10+ is required to register the CDC connectors.' }

$composeArgs = @('compose', '--env-file', $EnvFile)
if ($ProjectName) { $composeArgs += @('-p', $ProjectName) }
$composeArgs += @(
    '-f', 'docker-compose.infra.yml',
    '-f', 'docker-compose.yml',
    '-f', 'docker-compose.application-cqrs-local.yml',
    '-f', 'docker-compose.recruitment-cqrs-local.yml',
    '-f', 'docker-compose.local.yml',
    '--profile', 'cqrs'
)
function Invoke-Compose([string[]]$Arguments) {
    & docker @composeArgs @Arguments
    if ($LASTEXITCODE -ne 0) { throw ('Docker Compose failed: ' + ($Arguments -join ' ')) }
}

Push-Location $repoRoot
try {
    Write-Host 'Validating local Compose configuration...'
    Invoke-Compose -Arguments @('config', '--quiet')
    if ($CheckOnly) {
        Write-Host 'Configuration valid. No containers or databases were changed.'
        return
    }

    Write-Host 'Starting local databases, messaging and search...'
    Invoke-Compose -Arguments @('up', '-d', '--wait', '--wait-timeout', "$StartupTimeoutSeconds",
        'postgres', 'mongodb', 'redis', 'kafka', 'elasticsearch', 'debezium', 'jaeger')

    Write-Host 'Preparing local service databases (also works with existing volumes)...'
    Invoke-Compose -Arguments @('--profile', 'local-setup', 'run', '--rm', '--no-deps', 'local-db-init')

    Write-Host 'Applying pending MongoDB migrations...'
    Invoke-Compose -Arguments @('exec', '-T', 'mongodb', 'sh', '/local-setup/apply-mongo-migrations.sh')

    Write-Host 'Starting all backend services and waiting for their health checks...'
    $startup = @('up', '-d', '--wait', '--wait-timeout', "$StartupTimeoutSeconds")
    if ($SkipBuild) { $startup += '--no-build' } else { $startup += '--build' }
    Invoke-Compose -Arguments $startup

    foreach ($service in @('application', 'company', 'jobs')) {
        Write-Host "Preparing and registering $service CDC..."
        Invoke-Compose -Arguments @('--profile', 'cqrs-setup', 'run', '--rm', '--no-deps', "$service-cdc-init")
        & python infrastructure/debezium/register-application-cdc.py --service $service --timeout 180
        if ($LASTEXITCODE -ne 0) { throw "$service CDC registration failed; inspect Debezium logs." }
    }

    Invoke-Compose -Arguments @('ps')
    $gatewayPort = Get-Setting 'GATEWAY_PORT'
    if ([string]::IsNullOrWhiteSpace($gatewayPort)) { $gatewayPort = '8000' }
    Write-Host "Backend ready. Gateway: http://localhost:$gatewayPort ; Swagger: http://localhost:$gatewayPort/docs/"
} finally {
    Pop-Location
}
