# Shiguang Market - stop all services started by start-all.ps1
# 停止：Python 8001 / Java 统计 8002 / Java 主后端 3000 / 前端预览 4173
# 先按 .run\*.pid 停止，再按端口兜底；命令行匹配仅限本项目进程，不误杀无关程序。
#
# Usage: powershell -ExecutionPolicy Bypass -File .\stop-all.ps1
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$runDir = Join-Path $root '.run'
$ports = @{ 'py' = 8001; 'java' = 8002; 'java-backend' = 3000; 'web' = 4173 }
$stopped = 0

function Stop-PidSafe([int]$procId, [string]$label) {
  $proc = Get-Process -Id $procId -ErrorAction SilentlyContinue
  if (-not $proc) { Write-Host ("[skip] {0,-12} pid {1} already stopped" -f $label, $procId); return $false }
  try {
    Stop-Process -Id $procId -Force -ErrorAction Stop
    Write-Host ("[stop] {0,-12} pid {1} ({2})" -f $label, $procId, $proc.ProcessName)
    return $true
  } catch {
    Write-Host ("[warn] {0,-12} pid {1} could not be stopped: {2}" -f $label, $procId, $_.Exception.Message)
    return $false
  }
}

function Get-Cmdline([int]$procId) {
  try {
    $cim = Get-CimInstance Win32_Process -Filter "ProcessId=$procId" -ErrorAction Stop
    if ($cim) { return [string]$cim.CommandLine }
  } catch { }
  return ''
}

# 判断端口兜底命中的进程是否属于本项目（兼容新 Java 主后端与旧 Node 遗留进程）
function Test-OurProcess([string]$name, [string]$cmd) {
  $inProject = $cmd -match [regex]::Escape($root)
  switch ($name) {
    'java-backend' {
      # 新 Java 主后端：com.shiguang.Main；旧 Node 遗留：src/index.js（仅在 3000 端口兜底时出现）
      return ($cmd -match 'com\.shiguang\.Main') -or ($cmd -match 'src[\\/]index\.js')
    }
    'java' {
      return ($cmd -match 'StatsServer') -and $inProject
    }
    'py' {
      return ($cmd -match 'service\.py') -and $inProject
    }
    'web' {
      return ($cmd -match 'vite\.js\s+preview') -and $inProject
    }
  }
  return $false
}

# 1) stop processes recorded in .run\*.pid（含旧遗留 node.pid 清理）
foreach ($name in 'web', 'java-backend', 'java', 'py', 'node') {
  $file = Join-Path $runDir "$name.pid"
  if (Test-Path -LiteralPath $file) {
    $raw = (Get-Content -LiteralPath $file -Raw).Trim()
    if ($raw -match '^\d+$') {
      if (Stop-PidSafe ([int]$raw) $name) { $stopped++ }
    }
    Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
  }
}

# 2) fallback: stop leftover processes listening on the project ports
Start-Sleep -Milliseconds 400
foreach ($name in $ports.Keys) {
  $port = $ports[$name]
  $owner = $null
  try {
    $c = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction Stop | Select-Object -First 1
    if ($c) { $owner = [int]$c.OwningProcess }
  } catch { }
  if (-not $owner) { continue }
  $proc = Get-Process -Id $owner -ErrorAction SilentlyContinue
  if (-not $proc) { continue }
  $cmd = Get-Cmdline $owner
  if (Test-OurProcess $name $cmd) {
    if (Stop-PidSafe $owner $name) { $stopped++ }
  } else {
    Write-Host ("[keep] port {0} pid {1} ({2}) does not look like a Shiguang Market process; left untouched" -f $port, $owner, $proc.ProcessName)
  }
}

if (Test-Path -LiteralPath $runDir) {
  Get-ChildItem -LiteralPath $runDir -Filter '*.pid' -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
}
Write-Host ("All services stopped ({0} process(es))." -f $stopped)
