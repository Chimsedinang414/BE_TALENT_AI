param([Parameter(Mandatory = $true)][string]$FrontendPath)
$ErrorActionPreference = 'Stop'
$frontendRoot = (Resolve-Path -LiteralPath $FrontendPath).Path
$manifest = Join-Path $frontendRoot 'package.json'
if (-not (Test-Path -LiteralPath $manifest)) { throw 'Frontend package.json was not found.' }
$package = Get-Content -LiteralPath $manifest -Raw -Encoding UTF8 | ConvertFrom-Json
if ($package.name -ne 'talentai-web') { throw 'Expected the talentai-web frontend repository.' }
$envPath = Join-Path $frontendRoot '.env.local'
if (Test-Path -LiteralPath $envPath) { $content = [System.IO.File]::ReadAllText($envPath) }
else { $content = [System.IO.File]::ReadAllText((Join-Path $frontendRoot '.env.example')) }
$values = [ordered]@{
    DATA_MODE = 'mock'
    ADMIN_DATA_MODE = 'real'
    COMPANY_DATA_MODE = 'real'
    JOB_DATA_MODE = 'real'
    ADMIN_CATALOG_DATA_MODE = 'real'
    BACKEND_API_URL = 'http://localhost:8000/api/v1'
    BACKEND_TIMEOUT_MS = '20000'
}
foreach ($key in $values.Keys) {
    $pattern = '(?m)^' + [regex]::Escape($key) + '=.*$'
    $line = $key + '=' + $values[$key]
    if ([regex]::IsMatch($content, $pattern)) { $content = [regex]::Replace($content, $pattern, $line) }
    else { $content = $content.TrimEnd() + "`n" + $line + "`n" }
}
[System.IO.File]::WriteAllText($envPath, $content, [System.Text.UTF8Encoding]::new($false))
Write-Output 'Configured frontend .env.local: gateway 8000; real admin, company, jobs and catalog; unsupported admin APIs closed; other settings preserved.'
