param([switch]$KeepInfrastructure)
$ErrorActionPreference = 'Stop'
$composeFile = Join-Path $PSScriptRoot 'docker-compose.yml'
$projectName = 'talentai-application-cqrs-qa'
try {
    docker volume create talentai-cqrs-maven | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not prepare the Maven dependency cache' }
    docker compose -p $projectName -f $composeFile up -d --wait --wait-timeout 240 postgres kafka elasticsearch connect
    if ($LASTEXITCODE -ne 0) { throw 'CQRS test infrastructure did not become healthy' }
    docker compose -p $projectName -f $composeFile run --rm tests
    if ($LASTEXITCODE -ne 0) { throw 'CQRS tests failed; inspect services/application-service/target/surefire-reports' }
} finally {
    if (-not $KeepInfrastructure) {
        # Project is fixed above and isolated from the development stack. Preserve Maven cache.
        docker compose -p $projectName -f $composeFile down
    }
}
