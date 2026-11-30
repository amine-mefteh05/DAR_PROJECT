# End-to-end check of the running stack (start it first with .\scripts\start-backend.ps1).
# Plays the demo narrative through RMI, CORBA, JMS and UDP and fails at the first unmet expectation.
# It leaves one resolved incident in the data: run .\scripts\reset-demo.ps1 before recording a demo.
. "$PSScriptRoot\common.ps1"
Use-Jdk21

$jar = Join-Path $script:RepoRoot 'resqnet-field-sim\target\resqnet-field-sim.jar'
if (-not (Test-Path $jar)) {
    Invoke-Maven @('-B', '-q', '-pl', 'resqnet-field-sim', '-am', '-DskipTests', 'package')
}
& (Join-Path $env:JAVA_HOME 'bin\java.exe') -cp $jar (Join-Path $PSScriptRoot 'e2e\EndToEndCheck.java')
if ($LASTEXITCODE -ne 0) { throw 'End-to-end check failed' }
