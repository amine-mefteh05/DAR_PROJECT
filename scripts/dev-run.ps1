# Development mode: infrastructure in Docker, coordination server and field simulator on the host
# (fast edit / run cycle from the sources). Usage:
#   .\scripts\dev-run.ps1 server      (terminal 1)
#   .\scripts\dev-run.ps1 field-sim   (terminal 2)
param(
    [Parameter(Mandatory = $true)][ValidateSet('server', 'field-sim')][string]$Component
)
. "$PSScriptRoot\common.ps1"
Use-Jdk21

Push-Location $script:RepoRoot
try {
    # The containerised server/simulator would compete for the same ports and unit codes.
    docker compose stop field-sim server
    docker compose up -d postgres artemis decision-engine
} finally {
    Pop-Location
}

$module = "resqnet-$Component"
$jar = Join-Path $script:RepoRoot "$module\target\$module.jar"
Invoke-Maven @('-B', '-q', '-pl', $module, '-am', '-DskipTests', 'package')
& "$env:JAVA_HOME\bin\java.exe" -jar $jar
