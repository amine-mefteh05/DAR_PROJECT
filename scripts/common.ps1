# Shared helpers for the RESQNET PowerShell scripts (Windows PowerShell 5.1 compatible).
# Native tools (docker, maven) write progress to stderr: failures are detected through $LASTEXITCODE,
# not through $ErrorActionPreference, which would turn normal stderr output into errors on PowerShell 5.1.

$ErrorActionPreference = 'Continue'
$script:RepoRoot = Split-Path -Parent $PSScriptRoot

function Get-JavaMajor([string]$javaHome) {
    $java = Join-Path $javaHome 'bin\java.exe'
    if (-not (Test-Path $java)) { return 0 }
    $release = Join-Path $javaHome 'release'
    if (Test-Path $release) {
        $line = Get-Content $release | Where-Object { $_ -like 'JAVA_VERSION=*' } | Select-Object -First 1
        if ($line -match '"(\d+)') { return [int]$Matches[1] }
    }
    return 0
}

# Returns a JDK 21+ home: JAVA_HOME if suitable, otherwise the usual installation folders.
function Find-Jdk21 {
    if ($env:JAVA_HOME -and ((Get-JavaMajor $env:JAVA_HOME) -ge 21)) { return $env:JAVA_HOME }
    $candidates = @()
    $candidates += Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-2*' -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem 'C:\Program Files\Java' -Directory -Filter 'jdk-2*' -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem 'C:\Program Files\Microsoft' -Directory -Filter 'jdk-2*' -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem "$env:USERPROFILE\.jdks" -Directory -ErrorAction SilentlyContinue
    $candidates += Get-ChildItem "$env:APPDATA\Code\User\globalStorage\pleiades.java-extension-pack-jdk\java" -Directory -ErrorAction SilentlyContinue
    foreach ($c in $candidates) {
        $major = Get-JavaMajor $c.FullName
        if ($major -eq 21) { return $c.FullName }
    }
    foreach ($c in $candidates) {
        if ((Get-JavaMajor $c.FullName) -ge 21) { return $c.FullName }
    }
    throw 'No JDK 21 found. Install Temurin 21 (https://adoptium.net) or set JAVA_HOME to a JDK 21.'
}

function Use-Jdk21 {
    $jdk = Find-Jdk21
    $env:JAVA_HOME = $jdk
    $env:Path = "$jdk\bin;$env:Path"
    Write-Host "Using JDK: $jdk" -ForegroundColor DarkGray
}

function Invoke-Maven([string[]]$arguments) {
    Push-Location $script:RepoRoot
    try {
        & "$script:RepoRoot\mvnw.cmd" @arguments
        if ($LASTEXITCODE -ne 0) { throw "Maven failed (exit code $LASTEXITCODE)" }
    } finally {
        Pop-Location
    }
}
