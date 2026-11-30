# Starts a JavaFX operator console on the host (several consoles can run side by side,
# e.g. one per coordination center).
#   .\scripts\start-console.ps1                      -> sign-in screen
#   .\scripts\start-console.ps1 -User ariana.dispatch -> signs in automatically with a demo account
param(
    [string]$User = '',
    [switch]$Rebuild
)
. "$PSScriptRoot\common.ps1"
Use-Jdk21

$jar = Join-Path $script:RepoRoot 'resqnet-console\target\resqnet-console.jar'
if ($Rebuild -or -not (Test-Path $jar)) {
    Write-Host 'Building the console...' -ForegroundColor Cyan
    Invoke-Maven @('-B', '-q', '-pl', 'resqnet-console', '-am', '-DskipTests', 'package')
}

$javaArgs = @()
if ($User) { $javaArgs += "-Dresqnet.autologin=$User" }
$javaArgs += @('-jar', $jar)
& "$env:JAVA_HOME\bin\java.exe" @javaArgs
