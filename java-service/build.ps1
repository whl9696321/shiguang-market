# Build the Java stats service and run basic checks.
# Usage (from java-service directory):
#   powershell -ExecutionPolicy Bypass -File .\build.ps1
# Output: java-service\out\StatsServer.class (out is gitignored)
$ErrorActionPreference = 'Stop'
$ScriptDir = $PSScriptRoot

Push-Location $ScriptDir
try {
    if (-not (Test-Path 'out')) { New-Item -ItemType Directory -Path 'out' | Out-Null }

    # Compile: lib/* provides sqlite-jdbc / slf4j
    & javac -encoding UTF-8 -cp "lib/*" -d out src/StatsServer.java
    if ($LASTEXITCODE -ne 0) { throw "javac failed (exit code $LASTEXITCODE)" }

    $classFile = Join-Path $ScriptDir 'out\StatsServer.class'
    if (-not (Test-Path $classFile)) { throw "Missing build artifact: $classFile" }

    Write-Host 'Build OK: java-service\out\StatsServer.class'
    Write-Host 'Run: java -Dport=8002 -Ddb.path=..\backend\data\market.db -cp "out;lib/*" StatsServer'
}
finally {
    Pop-Location
}
