param([switch]$KeepInfrastructure)
$ErrorActionPreference = 'Stop'
$composeFile = Join-Path $PSScriptRoot 'docker-compose.yml'
$projectName = 'talentai-interviews-qa'
$serviceDirectory = Join-Path $PSScriptRoot '../../services/application-service'
$previousDb = $env:INTERVIEW_TEST_DB_URL
$previousSearch = $env:INTERVIEW_TEST_ELASTICSEARCH_URL
try {
    docker compose -p $projectName -f $composeFile up -d --wait --wait-timeout 240
    if ($LASTEXITCODE -ne 0) { throw 'Interview QA infrastructure did not become healthy' }
    $dbAddress = (docker compose -p $projectName -f $composeFile port postgres 5432).Trim()
    $searchAddress = (docker compose -p $projectName -f $composeFile port elasticsearch 9200).Trim()
    if ($dbAddress -notmatch '^127\.0\.0\.1:\d+$' -or $searchAddress -notmatch '^127\.0\.0\.1:\d+$') {
        throw 'Unexpected QA port bindings'
    }
    $env:INTERVIEW_TEST_DB_URL = "jdbc:postgresql://$dbAddress/application_qa_interviews"
    $env:INTERVIEW_TEST_ELASTICSEARCH_URL = "http://$searchAddress"
    Push-Location $serviceDirectory
    try {
        & mvn '-Dtest=InterviewApiIntegrationTests,InterviewTests,InterviewCdcProjectorTests,CoreArchitectureTests,OfferPolicyTests,StatusRequestBindingTests' '-Dspring.kafka.listener.auto-startup=false' clean test
        if ($LASTEXITCODE -ne 0) { throw 'Interview tests failed; inspect application-service/target/surefire-reports' }
    } finally { Pop-Location }
} finally {
    $env:INTERVIEW_TEST_DB_URL = $previousDb
    $env:INTERVIEW_TEST_ELASTICSEARCH_URL = $previousSearch
    if (-not $KeepInfrastructure) {
        docker compose -p $projectName -f $composeFile down
    }
}
