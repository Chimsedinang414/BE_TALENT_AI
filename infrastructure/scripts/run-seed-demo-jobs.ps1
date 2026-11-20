param(
    [string]$ContainerName = "searchjob-postgres"
)

$ErrorActionPreference = "Stop"

if ($ContainerName -notmatch '^[A-Za-z0-9_.-]+$') {
    throw "Invalid Docker container name: $ContainerName"
}

$sqlPath = Join-Path $PSScriptRoot "seed-demo-jobs.sql"
if (-not (Test-Path -LiteralPath $sqlPath -PathType Leaf)) {
    throw "Seed SQL file not found: $sqlPath"
}

$docker = Get-Command docker -ErrorAction SilentlyContinue
if (-not $docker) {
    throw "Docker CLI was not found. Install Docker Desktop and start the PostgreSQL container first."
}

$containerState = & $docker.Source inspect --format '{{.State.Running}}' $ContainerName 2>$null
if ($LASTEXITCODE -ne 0 -or $containerState -ne "true") {
    throw "PostgreSQL container '$ContainerName' is not running. Start it with: docker compose -f docker-compose.infra.yml up -d postgres"
}

$sql = [System.IO.File]::ReadAllText($sqlPath, [System.Text.Encoding]::UTF8)
$startInfo = [System.Diagnostics.ProcessStartInfo]::new()
$startInfo.FileName = $docker.Source
$startInfo.Arguments = "exec -i $ContainerName psql -X -v ON_ERROR_STOP=1 -U postgres -d searchjob_jobs"
$startInfo.UseShellExecute = $false
$startInfo.RedirectStandardInput = $true
$startInfo.RedirectStandardOutput = $true
$startInfo.RedirectStandardError = $true
$startInfo.StandardInputEncoding = [System.Text.UTF8Encoding]::new($false)

$process = [System.Diagnostics.Process]::new()
$process.StartInfo = $startInfo
if (-not $process.Start()) {
    throw "Could not start psql in container '$ContainerName'."
}

$stdoutTask = $process.StandardOutput.ReadToEndAsync()
$stderrTask = $process.StandardError.ReadToEndAsync()
$process.StandardInput.Write($sql)
$process.StandardInput.Close()
$process.WaitForExit()

$stdout = $stdoutTask.GetAwaiter().GetResult()
$stderr = $stderrTask.GetAwaiter().GetResult()
if ($stdout) { Write-Output $stdout.TrimEnd() }
if ($stderr) { Write-Error $stderr.TrimEnd() -ErrorAction Continue }

if ($process.ExitCode -ne 0) {
    throw "Demo job seed failed (psql exit code $($process.ExitCode))."
}

Write-Host "Demo jobs seed completed successfully in database 'searchjob_jobs'."
