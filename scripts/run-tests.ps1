# Runs every automated test:
#  1. Java unit + integration tests (Testcontainers PostgreSQL and decision-engine image, embedded Artemis,
#     real RMI / UDP sockets) - requires Docker;
#  2. Python decision-engine tests (pytest, including IIOP round trips) inside the engine image.
. "$PSScriptRoot\common.ps1"
Use-Jdk21

Write-Host '== Java: mvn verify ==' -ForegroundColor Cyan
Invoke-Maven @('-B', 'verify')

Write-Host '== Python decision engine: pytest ==' -ForegroundColor Cyan
Push-Location $script:RepoRoot
try {
    # --no-cache-filter: always re-run pytest (Docker would otherwise reuse a cached result of the test stage)
    docker build --no-cache-filter test -f decision-engine/Dockerfile --target test -t resqnet/decision-engine:test .
    if ($LASTEXITCODE -ne 0) { throw 'Python tests failed' }
} finally {
    Pop-Location
}
Write-Host 'All tests passed.' -ForegroundColor Green
