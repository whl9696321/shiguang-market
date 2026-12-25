# Build the x86-64 assembly verify module (needs w64devkit gcc, default D:\w64devkit\bin\gcc.exe)
# Usage: powershell -ExecutionPolicy Bypass -File .\build.ps1
$ErrorActionPreference = 'Stop'
$gcc = 'D:\w64devkit\bin\gcc.exe'
if (-not (Test-Path $gcc)) {
    throw "gcc not found: $gcc (edit this path in build.ps1, or install w64devkit)"
}
Push-Location $PSScriptRoot
try {
    & $gcc -O2 -Wall -Wextra -Wno-unused-parameter -o verify.exe main.c verify.s
    if ($LASTEXITCODE -ne 0) { throw 'gcc build failed' }
    Write-Host 'Build OK: asm\verify.exe'
    Write-Host ('demo: verify.exe 19900  ->  ' + ((& .\verify.exe 19900) -join ''))
    Write-Host ('demo: verify.exe --credit 3 0 5  ->  ' + ((& .\verify.exe --credit 3 0 5) -join ''))
}
finally { Pop-Location }