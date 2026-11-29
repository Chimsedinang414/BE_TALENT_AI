$ErrorActionPreference = 'Stop'
$composeFile = Join-Path $PSScriptRoot 'docker-compose.yml'
$projectName = 'talentai-recruitment-cqrs-qa'
try {
    docker volume create talentai-cqrs-maven | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'Could not create the Maven cache volume' }
    docker compose -p $projectName -f $composeFile up -d --wait postgres kafka elasticsearch connect
    if ($LASTEXITCODE -ne 0) { throw 'CQRS test infrastructure did not become healthy' }
    foreach ($service in @('tests-company', 'tests-jobs')) {
        docker compose -p $projectName -f $composeFile run --rm $service
        if ($LASTEXITCODE -ne 0) { throw "$service failed; inspect its target/surefire-reports" }
    }
} finally {
    # Only the isolated QA project's containers and data are removed. The Maven cache is retained.
    docker compose -p $projectName -f $composeFile down -v --remove-orphans
}
