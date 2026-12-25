# Shiguang Market - one click start all services
# Usage: powershell -ExecutionPolicy Bypass -File .\start-all.ps1
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$runDir = Join-Path $root '.run'
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

# locate toolchain (allow override via env vars)
$node = if ($env:SHIGUANG_NODE) { $env:SHIGUANG_NODE } else { (Get-Command node -ErrorAction SilentlyContinue).Source }
$py   = if ($env:SHIGUANG_PYTHON) { $env:SHIGUANG_PYTHON } else { (Get-Command python -ErrorAction SilentlyContinue).Source }
$java = if ($env:SHIGUANG_JAVA) { $env:SHIGUANG_JAVA } else { Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\java.exe' }
$javac = if ($env:SHIGUANG_JAVAC) { $env:SHIGUANG_JAVAC } else { Join-Path $env:USERPROFILE '.jdks\openjdk-27\bin\javac.exe' }
if (-not (Test-Path $java)) { $java = (Get-Command java -ErrorAction SilentlyContinue).Source }
if (-not (Test-Path $javac)) { $javac = (Get-Command javac -ErrorAction SilentlyContinue).Source }

function Save-Pid($name, $proc) { Set-Content -Path (Join-Path $runDir "$name.pid") -Value $proc.Id -Encoding ascii }
function Test-Url($url) { try { $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3; return $r.StatusCode -eq 200 } catch { return $false } }

# 1. Python image / recommend service :8001
if (-not (Test-Url 'http://127.0.0.1:8001/health')) {
  $p = Start-Process -FilePath $py -ArgumentList 'service.py' -WorkingDirectory (Join-Path $root 'py-service') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runDir 'py.out.log') -RedirectStandardError (Join-Path $runDir 'py.err.log')
  Save-Pid 'py' $p
  Start-Sleep -Seconds 2
}
Write-Host '[1/4] python-service  http://127.0.0.1:8001'

# 2. Java stats service :8002
if (-not (Test-Url 'http://127.0.0.1:8002/health')) {
  $jdir = Join-Path $root 'java-service'
  if (-not (Test-Path (Join-Path $jdir 'out\StatsServer.class'))) {
    New-Item -ItemType Directory -Force -Path (Join-Path $jdir 'out') | Out-Null
    & $javac -encoding UTF-8 -cp "$jdir\lib\*" -d (Join-Path $jdir 'out') (Join-Path $jdir 'src\StatsServer.java')
  }
  $cp = 'out;lib/sqlite-jdbc-3.55.0.0.jar;lib/slf4j-api-2.0.16.jar;lib/slf4j-nop-2.0.16.jar'
  $p = Start-Process -FilePath $java -ArgumentList '-Dfile.encoding=UTF-8','-cp',$cp,'StatsServer' -WorkingDirectory $jdir -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runDir 'java.out.log') -RedirectStandardError (Join-Path $runDir 'java.err.log')
  Save-Pid 'java' $p
  Start-Sleep -Seconds 2
}
Write-Host '[2/4] java-service    http://127.0.0.1:8002'

# 3. Node backend :3000 (seed database if missing)
if (-not (Test-Url 'http://127.0.0.1:3000/api/health')) {
  $bdir = Join-Path $root 'backend'
  if (-not (Test-Path (Join-Path $bdir 'data\market.db'))) {
    Push-Location $bdir; & $node src/seed.js; Pop-Location
  }
  $p = Start-Process -FilePath $node -ArgumentList 'src/index.js' -WorkingDirectory $bdir -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runDir 'node.out.log') -RedirectStandardError (Join-Path $runDir 'node.err.log')
  Save-Pid 'node' $p
  Start-Sleep -Seconds 2
}
Write-Host '[3/4] node-backend    http://127.0.0.1:3000'

# 4. Frontend preview :4173 (build dist if missing)
if (-not (Test-Url 'http://127.0.0.1:4173/')) {
  $fdir = Join-Path $root 'frontend'
  if (-not (Test-Path (Join-Path $fdir 'dist\index.html'))) {
    Push-Location $fdir; & $node (Join-Path $fdir 'node_modules\vite\bin\vite.js') build; Pop-Location
  }
  $p = Start-Process -FilePath $node -ArgumentList 'node_modules/vite/bin/vite.js','preview','--host','127.0.0.1','--port','4173' -WorkingDirectory $fdir -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runDir 'web.out.log') -RedirectStandardError (Join-Path $runDir 'web.err.log')
  Save-Pid 'web' $p
  Start-Sleep -Seconds 2
}
Write-Host '[4/4] frontend        http://127.0.0.1:4173'
Write-Host ''
Write-Host 'All services started. Open http://127.0.0.1:4173  (demo account: demo / 123456)'