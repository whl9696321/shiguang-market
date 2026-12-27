# Shiguang Market - stop all services started by start-all.ps1
# Usage: powershell -ExecutionPolicy Bypass -File .\stop-all.ps1
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$runDir = Join-Path $root '.run'
$ports = @{ 'py' = 8001; 'java' = 8002; 'node' = 3000; 'web' = 4173 }
$stopped = 0

function Stop-PidSafe([int]$procId, [string]$label) {
  $proc = Get-Process -Id $procId -ErrorAction SilentlyContinue
  if (-not $proc) { Write-Host ("[skip] {0,-6} pid {1} already stopped" -f $label, $procId); return $false }
  try {
    Stop-Process -Id $procId -Force -ErrorAction Stop
    Write-Host ("[stop] {0,-6} pid {1} ({2})" -f $label, $procId, $proc.ProcessName)
    return $true
  } catch {
    Write-Host ("[warn] {0,-6} pid {1} could not be stopped: {2}" -f $label, $procId, $_.Exception.Message)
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

# 1) stop processes recorded in .run\*.pid
foreach ($name in 'web', 'node', 'java', 'py') {
  $file = Join-Path $runDir "$name.pid"
  if (Test-Path -LiteralPath $file) {
    $raw = (Get-Content -LiteralPath $file -Raw).Trim()
    if ($raw -match '^\d+$') {
      if (Stop-PidSafe ([int]$raw) $name) { $stopped++ }
    }
    Remove-Item -LiteralPath $file -Force -ErrorAction SilentlyContinue
  }
}

# 2) fallback: stop leftover processes listening on the four project ports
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
  $ours = ($cmd -match 'shiguang-market') -or ($cmd -match 'src[\\/]index\.js') -or ($cmd -match 'vite.*preview') -or ($cmd -match 'StatsServer') -or ($cmd -match 'service\.py')
  if ($ours) {
    if (Stop-PidSafe $owner $name) { $stopped++ }
  } else {
    Write-Host ("[keep] port {0} pid {1} ({2}) does not look like a Shiguang Market process; left untouched" -f $port, $owner, $proc.ProcessName)
  }
}

if (Test-Path -LiteralPath $runDir) {
  Get-ChildItem -LiteralPath $runDir -Filter '*.pid' -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue
}
Write-Host ("All services stopped ({0} process(es))." -f $stopped)