# Build the x86-64 assembly verify module (prefer w64devkit gcc, fall back to PATH gcc)
# Usage: powershell -ExecutionPolicy Bypass -File .\build.ps1
# Output: asm\verify.exe (64-bit PE32+, GNU as Intel syntax)
$ErrorActionPreference = 'Stop'
$ScriptDir = $PSScriptRoot

# ---- 1) Locate gcc: prefer D:\w64devkit\bin\gcc.exe, then PATH ----
$gcc = $null
if (Test-Path 'D:\w64devkit\bin\gcc.exe') {
    $gcc = 'D:\w64devkit\bin\gcc.exe'
} else {
    $cmd = Get-Command gcc -ErrorAction SilentlyContinue
    if ($cmd) { $gcc = $cmd.Source }
}
if (-not $gcc) {
    throw 'gcc not found: install w64devkit to D:\w64devkit, or add gcc to PATH'
}
Write-Host "Using gcc: $gcc"

Push-Location $ScriptDir
try {
    # ---- 2) Compile and link ----
    & $gcc -O2 -Wall -Wextra -Werror -o verify.exe main.c verify.s
    if ($LASTEXITCODE -ne 0) { throw 'gcc build failed' }
    Write-Host 'Build OK: asm\verify.exe'

    # ---- 3) PE header check: must be PE32+ x86-64 (Machine 0x8664) ----
    $exe = Join-Path $ScriptDir 'verify.exe'
    $bytes = [System.IO.File]::ReadAllBytes($exe)
    $peOff = [BitConverter]::ToInt32($bytes, 0x3C)          # DOS header e_lfanew
    $machine = [BitConverter]::ToUInt16($bytes, $peOff + 4) # COFF Machine
    $magic = [BitConverter]::ToUInt16($bytes, $peOff + 24)  # OptionalHeader Magic
    if ($machine -ne 0x8664) {
        throw "PE Machine is not x86-64 (0x8664), got 0x$($machine.ToString('X4'))"
    }
    if ($magic -ne 0x20B) {
        throw "Not PE32+ (0x20B), got 0x$($magic.ToString('X4'))"
    }
    Write-Host 'PE check passed: PE32+ x86-64 (Machine 0x8664)'

    # ---- 4) Self-check helpers ----
    function Check-Verify([string]$Cents, [string]$ExpectCode, [Nullable[uint32]]$ExpectRaw) {
        $stdout = (& .\verify.exe $Cents 2>$null)
        if ($LASTEXITCODE -ne 0) { throw "verify $Cents exited non-zero" }
        $json = (($stdout -join "`n").Trim()) | ConvertFrom-Json
        if ($ExpectCode -ne '') {
            if ($json.code -ne $ExpectCode) { throw "verify $Cents code=$($json.code), expected $ExpectCode" }
        }
        if ($null -ne $ExpectRaw) {
            if ($json.raw -ne $ExpectRaw) { throw "verify $Cents raw=$($json.raw), expected $ExpectRaw" }
        }
        Write-Host ("OK: verify.exe {0} -> {1}" -f $Cents, ($json | ConvertTo-Json -Compress))
    }

    function Check-Credit([int]$A, [int]$B, [int]$C, [int]$Expect) {
        $stdout = (& .\verify.exe --credit $A $B $C 2>$null)
        if ($LASTEXITCODE -ne 0) { throw "credit $A $B $C exited non-zero" }
        $json = (($stdout -join "`n").Trim()) | ConvertFrom-Json
        if ([int]$json.credit -ne $Expect) { throw "credit $A $B $C = $($json.credit), expected $Expect" }
        Write-Host ("OK: verify.exe --credit {0} {1} {2} -> {3}" -f $A, $B, $C, $json.credit)
    }

    function Check-Invalid([string[]]$Rest) {
        $prev = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        $null = (& .\verify.exe @Rest 2>&1 | Out-Null)
        $code = $LASTEXITCODE
        $ErrorActionPreference = $prev
        if ($code -eq 0) { throw "invalid args [$($Rest -join ' ')] were accepted (exit 0)" }
        Write-Host ("OK: invalid args [{0}] rejected (exit {1})" -f ($Rest -join ' '), $code)
    }

    # ---- 5) Baseline and edge-case self-checks ----
    Check-Verify '19900' 'SG-7869' 3039987869   # baseline: 199.00 yuan
    Check-Verify '199'   '' $null               # 199 cents: valid JSON only
    Check-Verify '0'     '' $null               # 0 cents: valid JSON only
    Check-Credit 3 1 5 117    # 100 + 15 - 3 + 5
    Check-Credit 3 0 5 120    # 100 + 15 + 5
    Check-Credit 0 100 0 0    # lower clamp 0
    Check-Credit 100 0 100 150 # upper clamp 150

    Check-Invalid @('abc')              # non-numeric
    Check-Invalid @('4294967296')      # above uint32
    Check-Invalid @('-5')               # negative
    Check-Invalid @('--credit')         # missing args
    Check-Invalid @('--credit', '3', '1')
    Check-Invalid @('--credit', '-1', '0', '0')

    Write-Host 'All self-checks passed.'
}
finally {
    Pop-Location
}
