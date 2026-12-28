# Shiguang Market - one click start all services
# 链路：Python 8001 -> Java 统计 8002 -> Java 主后端 3000 -> 前端预览 4173
# 注意：Node.js 仅作为前端 Vite 构建/预览工具，不再运行任何后端服务。
#
# Usage: powershell -ExecutionPolicy Bypass -File .\start-all.ps1 [-Rebuild] [-NoWeb] [-TimeoutSec 30]
param(
  [switch]$Rebuild,
  [switch]$NoWeb,
  [int]$TimeoutSec = 30
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$runDir = Join-Path $root '.run'
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

# ---------- tool discovery (override with SHIGUANG_NODE / SHIGUANG_PYTHON / SHIGUANG_JAVA / SHIGUANG_JAVAC) ----------
function First-Existing([string[]]$paths) {
  foreach ($p in $paths) { if ($p -and (Test-Path -LiteralPath $p)) { return $p } }
  return $null
}

$bdir = Join-Path $root 'backend'

# Node: 仅用于前端 vite build / preview（不再校验后端 better-sqlite3 原生模块）
$nodeCandidates = @()
if ($env:SHIGUANG_NODE) { $nodeCandidates += $env:SHIGUANG_NODE }
$nodeCandidates += @(Get-Command node.exe -ErrorAction SilentlyContinue | Where-Object { $_.Source } | ForEach-Object { $_.Source })
$nodeCandidates = @($nodeCandidates | Where-Object { $_ -and (Test-Path -LiteralPath $_) } | Select-Object -Unique)
$node = $null
foreach ($cand in $nodeCandidates) {
  try { & $cand -v 2>$null | Out-Null; if ($LASTEXITCODE -eq 0) { $node = $cand; break } } catch { continue }
}
if (-not $node) { Write-Host '[error] node.exe not found. Install Node.js 20+ or set SHIGUANG_NODE (only needed for the frontend Vite build/preview).'; exit 1 }
$nodeVer = (& $node -v 2>$null)

$py = $null
$pillowOk = $false
$pyCandidates = @()
if ($env:SHIGUANG_PYTHON) { $pyCandidates += $env:SHIGUANG_PYTHON }
$pyCandidates += @(Get-Command python.exe -ErrorAction SilentlyContinue | Where-Object { $_.Source } | ForEach-Object { $_.Source })
$pyFallback = $null
foreach ($cand in ($pyCandidates | Select-Object -Unique)) {
  if (-not (Test-Path -LiteralPath $cand)) { continue }
  try {
    & $cand -c 'import sys' 2>$null
    if ($LASTEXITCODE -ne 0) { continue }
    if (-not $pyFallback) { $pyFallback = $cand }
    & $cand -c 'import PIL' 2>$null
    if ($LASTEXITCODE -eq 0) { $py = $cand; $pillowOk = $true; break }
  } catch { }
}
if (-not $py) {
  $py = $pyFallback
  if ($py) {
    Write-Host '[fix] Pillow missing, installing with pip ...'
    & $py -m pip install -r (Join-Path $root 'py-service\requirements.txt') --disable-pip-version-check -q 2>$null
    & $py -c 'import PIL' 2>$null
    if ($LASTEXITCODE -eq 0) { $pillowOk = $true }
  }
}
if (-not $py) { Write-Host '[error] python.exe not found. Install Python 3.10+ or set SHIGUANG_PYTHON.'; exit 1 }
if (-not $pillowOk) {
  Write-Host ("[error] Pillow is required by py-service but missing for: {0}" -f $py)
  Write-Host ("        Run: `"{0}`" -m pip install -r py-service\requirements.txt" -f $py)
  exit 1
}

# Java / javac：优先环境变量 SHIGUANG_JAVA / SHIGUANG_JAVAC，其次本机 JDK27，最后 PATH
$java = $env:SHIGUANG_JAVA
if (-not ($java -and (Test-Path -LiteralPath $java))) {
  $java = First-Existing @((Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\java.exe'), (Get-Command java.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }))
}
$javac = $env:SHIGUANG_JAVAC
if (-not ($javac -and (Test-Path -LiteralPath $javac))) {
  $javac = First-Existing @((Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\javac.exe'), (Get-Command javac.exe -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }))
}
if (-not $java) { Write-Host '[error] java.exe not found. Install JDK 17+ or set SHIGUANG_JAVA.'; exit 1 }

$npm = $null
$nodeDir = Split-Path -Parent $node
$npm = First-Existing @((Join-Path $nodeDir 'npm.cmd'), (Get-Command npm.cmd -ErrorAction SilentlyContinue | ForEach-Object { $_.Source }))

# ---------- helpers ----------
function Test-Url([string]$url, [int]$timeoutSec = 3) {
  try {
    $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec $timeoutSec
    return ($r.StatusCode -ge 200 -and $r.StatusCode -lt 400)
  } catch { return $false }
}

function Get-ListenPid([int]$port) {
  try {
    $c = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction Stop | Select-Object -First 1
    if ($c) { return [int]$c.OwningProcess }
  } catch { }
  return $null
}

function Wait-Url([string]$url, [int]$seconds) {
  $deadline = (Get-Date).AddSeconds($seconds)
  while ((Get-Date) -lt $deadline) {
    if (Test-Url $url 2) { return $true }
    Start-Sleep -Milliseconds 500
  }
  return (Test-Url $url 2)
}

function Show-LogTail([string]$name) {
  $errFile = Join-Path $runDir "$name.err.log"
  if (Test-Path -LiteralPath $errFile) {
    $tail = Get-Content -LiteralPath $errFile -Tail 6 -ErrorAction SilentlyContinue
    if ($tail) { Write-Host ("---- $name.err.log ----"); $tail | ForEach-Object { Write-Host $_ } }
  }
}

$script:results = @()

function Start-ServiceIfNeeded([string]$name, [string]$label, [string]$exe, [string[]]$argList, [string]$workDir, [int]$port, [string]$healthUrl) {
  if (Test-Url $healthUrl) {
    $owner = Get-ListenPid $port
    Write-Host ("[skip] {0,-12} already healthy on port {1} (pid {2})" -f $label, $port, $owner)
    $script:results += [pscustomobject]@{ Service = $label; Url = $healthUrl; Status = 'already-running'; Pid = $owner }
    return $true
  }
  $owner = Get-ListenPid $port
  if ($owner) {
    $pname = (Get-Process -Id $owner -ErrorAction SilentlyContinue).ProcessName
    Write-Host ("[fail] {0,-12} port {1} is already used by pid {2} ({3}); stop it first" -f $label, $port, $owner, $pname)
    $script:results += [pscustomobject]@{ Service = $label; Url = $healthUrl; Status = 'port-in-use'; Pid = $owner }
    return $false
  }
  $outLog = Join-Path $runDir "$name.out.log"
  $errLog = Join-Path $runDir "$name.err.log"
  $proc = Start-Process -FilePath $exe -ArgumentList $argList -WorkingDirectory $workDir -WindowStyle Hidden -PassThru -RedirectStandardOutput $outLog -RedirectStandardError $errLog
  Set-Content -Path (Join-Path $runDir "$name.pid") -Value $proc.Id -Encoding ascii
  if (Wait-Url $healthUrl $TimeoutSec) {
    Write-Host ("[ok]   {0,-12} started on port {1} (pid {2})" -f $label, $port, $proc.Id)
    $script:results += [pscustomobject]@{ Service = $label; Url = $healthUrl; Status = 'started'; Pid = $proc.Id }
    return $true
  }
  Write-Host ("[fail] {0,-12} did not become healthy within {1}s (pid {2})" -f $label, $TimeoutSec, $proc.Id)
  Show-LogTail $name
  $script:results += [pscustomobject]@{ Service = $label; Url = $healthUrl; Status = 'unhealthy'; Pid = $proc.Id }
  return $false
}

$failed = $false
Write-Host ("[tool] node {0}  {1}  (frontend build/preview only)" -f $nodeVer, $node)
Write-Host ("[tool] python  {0}" -f $py)
Write-Host ("[tool] java    {0}" -f $java)

# ---------- 1. Python image / recommend service :8001 ----------
$pyOk = Start-ServiceIfNeeded -name 'py' -label 'python' -exe $py -argList @('service.py') -workDir (Join-Path $root 'py-service') -port 8001 -healthUrl 'http://127.0.0.1:8001/health'
if (-not $pyOk) { $failed = $true }

# ---------- 2. Java stats service :8002 (compile when source is newer than class) ----------
if (-not (Test-Url 'http://127.0.0.1:8002/health')) {
  $jdir = Join-Path $root 'java-service'
  $srcFile = Join-Path $jdir 'src\StatsServer.java'
  $clsFile = Join-Path $jdir 'out\StatsServer.class'
  $needCompile = $Rebuild -or (-not (Test-Path -LiteralPath $clsFile))
  if (-not $needCompile) {
    $needCompile = (Get-Item -LiteralPath $srcFile).LastWriteTimeUtc -gt (Get-Item -LiteralPath $clsFile).LastWriteTimeUtc
  }
  if ($needCompile) {
    if (-not $javac) { Write-Host '[error] javac.exe not found and java-service needs recompiling.'; $failed = $true }
    else {
      Write-Host '[build] compiling java-service...'
      New-Item -ItemType Directory -Force -Path (Join-Path $jdir 'out') | Out-Null
      Push-Location $jdir
      try { & $javac -encoding UTF-8 -cp 'lib/*' -d 'out' 'src/StatsServer.java' } finally { Pop-Location }
    }
  }
}
$statsDb = Join-Path $bdir 'data\market.db'
$javaOk = Start-ServiceIfNeeded -name 'java' -label 'java' -exe $java -argList @('-Dfile.encoding=UTF-8', '-Dport=8002', "-Ddb.path=$statsDb", '-cp', 'out;lib/sqlite-jdbc-3.55.0.0.jar;lib/slf4j-api-2.0.16.jar;lib/slf4j-nop-2.0.16.jar', 'StatsServer') -workDir (Join-Path $root 'java-service') -port 8002 -healthUrl 'http://127.0.0.1:8002/health'
if (-not $javaOk) { $failed = $true }

# ---------- 3. Java main backend :3000 ----------
# 3.1 编译主后端（源码比 class 新，或 -Rebuild，或 out 缺失时重新编译）
$backendOut = Join-Path $bdir 'out'
$srcFiles = @(Get-ChildItem -LiteralPath (Join-Path $bdir 'src') -Recurse -Filter '*.java' -ErrorAction SilentlyContinue)
$outFiles = @(Get-ChildItem -LiteralPath $backendOut -Recurse -Filter '*.class' -ErrorAction SilentlyContinue)
$needCompile = $Rebuild -or ($outFiles.Count -eq 0)
if (-not $needCompile -and $srcFiles.Count -gt 0 -and $outFiles.Count -gt 0) {
  $newestSrc = ($srcFiles | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1).LastWriteTimeUtc
  $newestOut = ($outFiles | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1).LastWriteTimeUtc
  $needCompile = $newestSrc -gt $newestOut
}
if ($needCompile) {
  Write-Host '[build] compiling Java main backend (backend/build.ps1)...'
  if ($javac) { & (Join-Path $bdir 'build.ps1') -Javac $javac }
  else { & (Join-Path $bdir 'build.ps1') }
  if ($LASTEXITCODE -ne 0) { Write-Host '[error] Java main backend build failed.'; $failed = $true }
}

# 3.2 首次无数据库时先运行 com.shiguang.Seed 写入演示数据
$dbFile = Join-Path $bdir 'data\market.db'
$uploadDir = Join-Path $bdir 'uploads'
$mainProps = @(
  '-Dfile.encoding=UTF-8',
  '-Dsg.port=3000',
  "-Dsg.db=$dbFile",
  "-Dsg.upload=$uploadDir",
  '-Dsg.pyUrl=http://127.0.0.1:8001',
  '-Dsg.javaUrl=http://127.0.0.1:8002',
  "-Dsg.root=$root"
)
if (-not (Test-Path -LiteralPath $dbFile)) {
  if (-not $pyOk) { Write-Host '[warn] database missing but python service is down; seeding may store empty theme colors.' }
  Write-Host '[build] first run: seeding demo data via com.shiguang.Seed ...'
  Push-Location $bdir
  try {
    & $java @mainProps -cp 'out;lib/*' com.shiguang.Seed
    if ($LASTEXITCODE -ne 0) { Write-Host '[error] seed failed'; $failed = $true }
  } finally { Pop-Location }
}

# 3.3 启动 Java 主后端（pid: .run\java-backend.pid，日志: .run\java-backend.*.log）
$backendOk = Start-ServiceIfNeeded -name 'java-backend' -label 'java-backend' -exe $java -argList (@($mainProps) + @('-cp', 'out;lib/*', 'com.shiguang.Main')) -workDir $bdir -port 3000 -healthUrl 'http://127.0.0.1:3000/api/health'
if (-not $backendOk) { $failed = $true }

# ---------- 4. Frontend preview :4173 (build dist when missing / stale) ----------
if (-not $NoWeb) {
  $fdir = Join-Path $root 'frontend'
  $distIndex = Join-Path $fdir 'dist\index.html'
  if (-not (Test-Path -LiteralPath (Join-Path $fdir 'node_modules'))) {
    if ($npm) { Write-Host '[build] installing frontend dependencies...'; Push-Location $fdir; try { & $npm install --no-audit --no-fund } finally { Pop-Location } }
    else { Write-Host '[error] frontend/node_modules is missing and npm.cmd was not found.'; $failed = $true }
  }
  # 前端代理目标默认指向 Java 主后端 3000（可通过 VITE_API_TARGET 覆盖）
  if (-not $env:VITE_API_TARGET) { $env:VITE_API_TARGET = 'http://127.0.0.1:3000' }
  $needBuild = $Rebuild -or (-not (Test-Path -LiteralPath $distIndex))
  if (-not $needBuild) {
    $distTime = (Get-Item -LiteralPath $distIndex).LastWriteTimeUtc
    $srcTime = (Get-ChildItem -LiteralPath (Join-Path $fdir 'src') -Recurse -File | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1).LastWriteTimeUtc
    $idxTime = (Get-Item -LiteralPath (Join-Path $fdir 'index.html')).LastWriteTimeUtc
    $needBuild = ($srcTime -gt $distTime) -or ($idxTime -gt $distTime)
  }
  if ($needBuild -and -not (Test-Url 'http://127.0.0.1:4173/')) {
    Write-Host '[build] building frontend (vite build)...'
    Push-Location $fdir
    try {
      & $node (Join-Path $fdir 'node_modules\vite\bin\vite.js') build
      if ($LASTEXITCODE -ne 0) { Write-Host '[error] frontend build failed'; $failed = $true }
    } finally { Pop-Location }
  }
  if (Test-Path -LiteralPath $distIndex) {
    # 监听 0.0.0.0：本机 http://127.0.0.1:4173 照常用，同一局域网的同学/老师也能用 http://<本机IP>:4173 访问
    $webOk = Start-ServiceIfNeeded -name 'web' -label 'web' -exe $node -argList @('node_modules/vite/bin/vite.js', 'preview', '--host', '0.0.0.0', '--port', '4173', '--strictPort') -workDir $fdir -port 4173 -healthUrl 'http://127.0.0.1:4173/'
    if (-not $webOk) { $failed = $true }
  } else {
    Write-Host '[fail] frontend/dist/index.html not found; web preview not started'
    $failed = $true
  }
}

# ---------- summary ----------
Write-Host ''
Write-Host '=== Shiguang Market services ==='
foreach ($r in $script:results) {
  Write-Host ("{0,-12} {1,-44} {2,-16} pid {3}" -f $r.Service, $r.Url, $r.Status, $r.Pid)
}
if ($failed) {
  Write-Host ''
  Write-Host 'Some services failed. Check .run\*.err.log and run .\stop-all.ps1 before retrying.'
  exit 1
}
Write-Host ''
Write-Host 'All services ready. Open http://127.0.0.1:4173  (demo account: demo / 123456)'
Write-Host 'Stop with: powershell -ExecutionPolicy Bypass -File .\stop-all.ps1'
exit 0
