# Erases all data (PostgreSQL and Artemis volumes) and restarts the stack:
# the demo scenario is reloaded by the Flyway migrations, timestamps relative to "now".
. "$PSScriptRoot\common.ps1"
Push-Location $script:RepoRoot
try {
    docker compose down -v
    docker compose up -d
    Write-Host 'Demo data reset. Wait for "resqnet-server" to be healthy (docker compose ps).' -ForegroundColor Green
} finally {
    Pop-Location
}
