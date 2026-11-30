# Builds and starts the whole RESQNET backend in Docker:
# PostgreSQL, ActiveMQ Artemis, Python decision engine (CORBA), coordination server and fleet simulation.
. "$PSScriptRoot\common.ps1"

Push-Location $script:RepoRoot
try {
    docker compose up -d --build
    if ($LASTEXITCODE -ne 0) { throw 'docker compose failed' }
    Write-Host 'Waiting for the coordination server to become healthy...' -ForegroundColor Cyan
    for ($i = 0; $i -lt 60; $i++) {
        $health = docker inspect --format '{{.State.Health.Status}}' resqnet-server
        if ($health -eq 'healthy') { break }
        Start-Sleep -Seconds 2
    }
    docker compose ps
    Write-Host ''
    Write-Host 'Backend ready. Start an operator console with:  .\scripts\start-console.ps1' -ForegroundColor Green
    Write-Host 'Artemis web console: http://localhost:8161/console (resqnet / resqnet-dev-password)' -ForegroundColor DarkGray
} finally {
    Pop-Location
}
