# 拾光集市 · Java 主后端编译脚本
# 编译 backend\src\com\shiguang\*.java 到 backend\out，classpath 为 backend\lib\*，UTF-8 编码。
#
# 用法（项目根目录或 backend 目录均可）：
#   powershell -ExecutionPolicy Bypass -File .\backend\build.ps1
#   powershell -ExecutionPolicy Bypass -File .\backend\build.ps1 -Javac "C:\path\to\javac.exe"
#
# javac 发现顺序：-Javac 参数 > 环境变量 SHIGUANG_JAVAC > 本机 JDK27 > PATH 中的 javac.exe
[CmdletBinding()]
param(
    [string]$Javac
)

$ErrorActionPreference = 'Stop'
$backendDir = $PSScriptRoot
$srcDir = Join-Path $backendDir 'src'
$outDir = Join-Path $backendDir 'out'
$libDir = Join-Path $backendDir 'lib'

# ---------- javac 工具发现 ----------
if (-not ($Javac -and (Test-Path -LiteralPath $Javac))) {
    $Javac = $env:SHIGUANG_JAVAC
}
if (-not ($Javac -and (Test-Path -LiteralPath $Javac))) {
    $bundled = Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\javac.exe'
    if (Test-Path -LiteralPath $bundled) { $Javac = $bundled }
}
if (-not ($Javac -and (Test-Path -LiteralPath $Javac))) {
    $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cmd) { $Javac = $cmd.Source }
}
if (-not ($Javac -and (Test-Path -LiteralPath $Javac))) {
    Write-Host '[error] javac.exe not found. Install JDK 17+ or set SHIGUANG_JAVAC.'
    exit 1
}

# ---------- 收集源码（backend/src 下全部 .java，包名 com.shiguang） ----------
if (-not (Test-Path -LiteralPath $srcDir)) {
    Write-Host "[error] source directory not found: $srcDir"
    exit 1
}
$sources = @(Get-ChildItem -LiteralPath $srcDir -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
if ($sources.Count -eq 0) {
    Write-Host "[error] no .java sources under: $srcDir"
    exit 1
}

if (-not (Test-Path -LiteralPath $outDir)) {
    New-Item -ItemType Directory -Force -Path $outDir | Out-Null
}

Write-Host ("[build] javac : {0}" -f $Javac)
Write-Host ("[build] sources: {0} file(s) -> {1}" -f $sources.Count, $outDir)

Push-Location $backendDir
try {
    # lib/* 提供 sqlite-jdbc / gson / jbcrypt / zxing 等依赖；输出目录 out，UTF-8 源码
    & $Javac -encoding UTF-8 -cp 'lib/*' -d out $sources
    if ($LASTEXITCODE -ne 0) { throw "javac failed (exit code $LASTEXITCODE)" }
}
finally {
    Pop-Location
}

$mainClass = Join-Path $outDir 'com\shiguang\Main.class'
if (-not (Test-Path -LiteralPath $mainClass)) {
    throw "Missing build artifact: $mainClass"
}

Write-Host 'Build OK: backend\out (Java main backend compiled).'
Write-Host 'Run: java -Dfile.encoding=UTF-8 -cp "out;lib/*" com.shiguang.Main'
